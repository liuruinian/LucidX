"""Rebuild a reviewed local snapshot in an empty clone and time the first successful login."""

import argparse
import json
import subprocess
import sys
import time
import zipfile
from importlib import metadata
from pathlib import Path
from tempfile import TemporaryDirectory

import bundle


def materialize(package, clone, source):
    if not (clone / ".git").is_dir() or any(p.name != ".git" for p in clone.iterdir()):
        raise ValueError("A new no-checkout clone is required")
    bundle.verify_source(package, source)
    inventory = json.loads((package / "sources.json").read_text(encoding="utf-8"))
    with zipfile.ZipFile(package / "source.zip") as archive:
        for entry in archive.infolist():
            path = clone / bundle.safe_name(entry.filename)
            if not path.resolve().is_relative_to(clone.resolve()):
                raise ValueError("Unsafe clone path")
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open("xb") as output:
                output.write(archive.read(entry))
            if bundle.sha(path) != inventory[entry.filename]:
                raise ValueError("Source materialization mismatch")
    return len(inventory)


def prerequisites(clone):
    requirements = (clone / ".github/requirements.txt").read_text(encoding="utf-8").splitlines()
    for requirement in requirements:
        if not requirement.strip() or requirement.lstrip().startswith("#"):
            continue
        name, sep, version = requirement.partition("==")
        if not sep or metadata.version(name) != version:
            raise ValueError("Install pinned Python requirements in the isolated runner first")


def run(package, expected, report):
    if report.exists() or not report.parent.is_dir() or report.resolve().is_relative_to(package.resolve()):
        raise ValueError("Use a new report file outside the distribution")
    if expected != bundle.sha(package / bundle.CHECKSUMS):
        raise ValueError("Confirm SHA256SUMS through the trusted handoff first")
    bundle.verify_sums(package)
    source = json.loads((package / "source.json").read_text(encoding="utf-8"))
    if source["scope"] != "local" or source["commit"] != bundle.git("rev-parse", "HEAD"):
        raise ValueError("Require a reviewed local rehearsal based on this HEAD")
    result = {k: source[k] for k in ("scope", "version", "commit", "sourceSha256", "dirty", "inventorySha256")}
    result.update(
        steps=[],
        passed=False,
        method="local no-checkout clone plus verified source archive",
        cachePolicy="Runner toolchains, dependencies, Docker and verified APK caches may be reused",
    )
    start = time.monotonic()

    def elapsed():
        return round(time.monotonic() - start, 3)

    def step(name, operation):
        before = elapsed()
        row = {"stage": name, "code": 1}
        result["steps"].append(row)
        try:
            operation()
            row["code"] = 0
        except subprocess.CalledProcessError as exc:
            row["code"] = exc.returncode
            raise
        finally:
            row["seconds"] = round(elapsed() - before, 3)

    try:
        with TemporaryDirectory(prefix="lx-clean-") as temp:
            clone = Path(temp) / "src"

            def checkout():
                subprocess.run(
                    [
                        "git",
                        "clone",
                        "--quiet",
                        "--no-checkout",
                        "--no-local",
                        "--no-tags",
                        "--single-branch",
                        str(bundle.ROOT),
                        str(clone),
                    ],
                    check=True,
                    timeout=180,
                )
                commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=clone, timeout=30)
                if commit.decode().strip() != source["commit"]:
                    raise ValueError("Clone differs from expected base")
                result["sourceCount"] = materialize(package, clone, source)

            step("clone", checkout)
            step("prerequisites", lambda: prerequisites(clone))
            # Let the isolated Compose runner complete its cleanup even if the time gate fails.
            step(
                "build-to-smoke",
                lambda: subprocess.run(
                    [sys.executable, "-u", "lucidx-deploy/scripts/quickstart.py", "verify"],
                    cwd=clone,
                    check=True,
                    timeout=3600,
                ),
            )
            result["secondsThroughSmoke"] = elapsed()
            if result["secondsThroughSmoke"] >= 1800:
                raise ValueError("Clean build and smoke exceeded 30 minutes")
            step(
                "check-runtime",
                lambda: subprocess.run(
                    [sys.executable, ".github/scripts/check_runtime_dependencies.py"],
                    cwd=clone,
                    check=True,
                    timeout=180,
                ),
            )
        result["passed"] = True
    finally:
        result["totalSeconds"] = elapsed()
        bundle.write_json(report, result)
        print(json.dumps(result))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--package", type=Path, required=True)
    parser.add_argument("--checksums-sha256", required=True)
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    run(args.package.resolve(), args.checksums_sha256, args.report.resolve())
