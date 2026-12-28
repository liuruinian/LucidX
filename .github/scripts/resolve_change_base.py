"""Resolve a meaningful Git base for change-scoped quality gates."""

import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ZERO_SHA = re.compile(r"^0+$")
DEFAULT_BRANCH_REFS = ("origin/HEAD", "origin/main", "origin/master", "main", "master")


def _git(root: Path, *arguments: str) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["git", *arguments],
        cwd=root,
        capture_output=True,
        text=True,
        encoding="utf-8",
    )


def resolve(root: Path, requested: str | None) -> str | None:
    if requested and requested.strip() and not ZERO_SHA.fullmatch(requested.strip()):
        return requested.strip()

    head = _git(root, "rev-parse", "HEAD").stdout.strip()
    for reference in DEFAULT_BRANCH_REFS:
        result = _git(root, "merge-base", "HEAD", reference)
        if result.returncode == 0 and result.stdout.strip():
            baseline = result.stdout.strip()
            if baseline != head:
                return baseline
            parent = _git(root, "rev-parse", "--verify", "HEAD^")
            if parent.returncode == 0 and parent.stdout.strip():
                return parent.stdout.strip()
    return None


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("requested", nargs="?", default="")
    parser.add_argument("--root", type=Path, default=ROOT)
    arguments = parser.parse_args()
    baseline = resolve(arguments.root, arguments.requested)
    if not baseline:
        print("Unable to resolve a Git baseline for change-scoped checks", file=sys.stderr)
        sys.exit(2)
    print(baseline)


if __name__ == "__main__":
    main()
