"""Publish new private GHCR candidate tags only in a protected workflow, never during a local rehearsal."""

import argparse
import json
import os
import re
import subprocess
from pathlib import Path

import bundle
import supply
from delivery import targets


def available(ref):
    probe = subprocess.run(["docker", "manifest", "inspect", ref], capture_output=True, timeout=80)
    reason = probe.stderr.decode("utf-8", errors="replace").lower()
    if probe.returncode == 0 or not any(t in reason for t in ("manifest unknown", "no such manifest:")):
        raise ValueError("Existing image or unconfirmed registry state. Do not overwrite a candidate.")


def push(ref, identifier):
    result = supply.run("docker", "push", ref, timeout=840)
    matches = re.findall(r"\bdigest: (sha256:[0-9a-f]{64})\b", result)
    if len(matches) != 1:
        raise ValueError("Cannot confirm pushed manifest")
    pinned = ref.rsplit(":", 1)[0] + "@" + matches[0]
    supply.run("docker", "pull", pinned)
    if supply.run("docker", "image", "inspect", pinned, "--format", "{{.Id}}") != identifier:
        raise ValueError("Registry content does not match scanned image")
    return pinned


def publish(root, output):
    env = os.environ
    if (
        env.get("GITHUB_ACTIONS") != "true"
        or env.get("GITHUB_REF_PROTECTED") != "true"
        or env.get("GITHUB_EVENT_NAME") != "workflow_dispatch"
        or env.get("LX_PRIVATE_PACKAGES") != "confirmed"
    ):
        raise ValueError("Requires protected private candidate environment")
    bundle.verify_sums(root)
    info = json.loads((root / "release.json").read_text(encoding="utf-8"))
    identity = bundle.identity(True)
    if (
        any(info[key] != value for key, value in identity.items())
        or info["commit"] != env["GITHUB_SHA"]
        or env["GITHUB_REF"] != "refs/tags/v" + identity["version"]
    ):
        raise ValueError("Expected a protected tag of this release")
    refs, _ = targets(info, "ghcr.io/" + env["GITHUB_REPOSITORY"].lower(), "sha-" + info["commit"])
    for name, ref in refs.items():
        data = info["images"][name]
        if (
            ref != data["reference"]
            or supply.run("docker", "image", "inspect", ref, "--format", "{{.Id}}") != data["imageID"]
        ):
            raise ValueError("Local candidate drift")
        available(ref)
    output.mkdir(parents=True, exist_ok=False)
    images = {name: push(ref, info["images"][name]["imageID"]) for name, ref in refs.items()}
    bundle.write_json(output / "images.json", images)
    bundle.write_json(
        output / "promotion.json",
        {
            **identity,
            "sourceSha256": info["sourceSha256"],
            "checksumsSha256": bundle.sha(root / bundle.CHECKSUMS),
            "imagesSha256": bundle.sha(output / "images.json"),
        },
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=Path)
    parser.add_argument("destination", type=Path)
    args = parser.parse_args()
    publish(args.package, args.destination)
