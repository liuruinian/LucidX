"""Build an offline, checksum-verifiable distribution. The default workflow has no registry writes."""

import argparse
import re
import sys
from pathlib import Path

import bundle
import supply

sys.path.insert(0, str(bundle.ROOT / "lucidx-deploy/scripts"))
import local_engine
from quickstart import APPLICATIONS, images


def targets(info, registry, tag):
    images(tag)
    if info["scope"] == "local":
        if registry != "lucidx" or not re.fullmatch(r"(?:local|dev|d[0-9]+)-[a-z0-9][a-z0-9._-]*", tag):
            raise ValueError("Local snapshots require a dedicated local Docker tag")
        revision = "local-" + tag
    elif (
        info["scope"] == "candidate"
        and re.fullmatch(r"ghcr\.io/[a-z0-9][a-z0-9-]*/[a-z0-9][a-z0-9._-]*", registry)
        and re.fullmatch("[0-9a-f]{40}", info["commit"])
        and tag == "sha-" + info["commit"]
    ):
        revision = info["commit"]
    else:
        raise ValueError("Only approved immutable candidate references can be packaged")
    return {name: f"{registry}/{name}:{tag}" for name in APPLICATIONS}, revision


def package(root, registry, tag, commercial):
    local_engine.require()
    info = bundle.snapshot(root, commercial)
    refs, revision = targets(info, registry, tag)
    for sub in ("sbom", "oci"):
        (root / sub).mkdir()
    databases = supply.databases()
    lock, licenses = supply.catalog("frontend-lock", root)
    inventory = {"frontend-lock": licenses}
    artifacts = {}
    for role, ref in sorted(refs.items()):
        artifacts[role], inventory[role] = supply.export(role, ref, revision, root)
    if databases != supply.databases():
        raise ValueError("Vulnerability databases changed while packaging")
    if commercial and info["commit"] != bundle.identity(True)["commit"]:
        raise ValueError("Build checkout changed during packaging")
    bundle.write_json(
        root / "third-party.json",
        {
            "legalApproval": "required",
            "columns": ["name", "version", "type", "declaredLicenses", "needsReview"],
            "inventory": inventory,
        },
    )
    bundle.write_json(
        root / "release.json",
        {
            **info,
            "revisionLabel": revision,
            "images": artifacts,
            "buildDependencies": lock,
            "trivyDatabases": databases,
            "approval": "separate-record-required",
            "releaseNotes": "RELEASE_NOTES.md",
        },
    )
    bundle.write_sums(root)
    bundle.verify_sums(root)
    print("Verified", info["scope"], info["version"], "SHA256SUMS", bundle.sha(root / bundle.CHECKSUMS))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--local", action="store_true")
    group.add_argument("--commercial", action="store_true")
    parser.add_argument("--tag", required=True)
    parser.add_argument("--registry", default="lucidx")
    parser.add_argument("--output", type=Path, required=True)
    opts = parser.parse_args()
    package(opts.output, opts.registry, opts.tag, opts.commercial)


if __name__ == "__main__":
    main()
