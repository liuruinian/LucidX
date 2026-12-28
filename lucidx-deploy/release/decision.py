"""Require separately approved, immutable evidence. Local artifacts can never authorize a rollout."""

import argparse
import json
import os
import re
from hashlib import sha256
from pathlib import Path

from bundle import sha, version

REQUIRED = frozenset(
    {
        "regression",
        "isolation",
        "authMultiInstance",
        "codegen",
        "cleanStart",
        "performance",
        "backupRestore",
        "upgradeRollback",
        "kubernetes",
        "security",
        "legal",
        "customerPilot",
        "support",
        "staging",
    }
)
DIGEST = re.compile("[a-f0-9]{64}")


def read_pinned(path, expected):
    if not DIGEST.fullmatch(expected) or path.is_symlink() or not path.is_file() or path.stat().st_size > 131072:
        raise ValueError("Independent approved record digest required")
    raw = path.read_bytes()
    if sha256(raw).hexdigest() != expected:
        raise ValueError("Approval record was changed")
    return json.loads(raw)


def check(release, evidence, checksums):
    if (
        release.get("scope") != "candidate"
        or release.get("dirty") is not False
        or release.get("isolation") != "ROW"
        or release.get("database") != "PostgreSQL 16"
        or not re.fullmatch("[0-9a-f]{40}", release.get("commit", ""))
        or not DIGEST.fullmatch(release.get("sourceSha256", ""))
        or "-" in version(release.get("version", ""), commercial=True)
    ):
        raise ValueError("Only a final tagged PostgreSQL 16 ROW candidate can be promoted")
    if (
        not DIGEST.fullmatch(release.get("imagesSha256", ""))
        or any(release[k] != evidence.get(k) for k in ("commit", "version", "sourceSha256", "imagesSha256"))
        or not DIGEST.fullmatch(checksums)
        or evidence.get("checksumsSha256") != checksums
    ):
        raise ValueError("Approvals do not identify this exact release")
    for key in sorted(REQUIRED):
        proof = evidence.get("checks", {}).get(key, {})
        if proof.get("status") != "approved" or not DIGEST.fullmatch(proof.get("evidenceSha256", "")):
            raise ValueError(f"Missing independent approval for {key}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--promotion", type=Path, required=True)
    parser.add_argument("--approval", type=Path, required=True)
    args = parser.parse_args()
    record = read_pinned(args.approval, os.environ.get("LX_APPROVAL_SHA256", ""))
    receipt = json.loads(args.promotion.read_text(encoding="utf-8"))
    if receipt["commit"] != os.environ["GITHUB_SHA"] or receipt["imagesSha256"] != sha(
        args.promotion.with_name("images.json")
    ):
        raise ValueError("Workflow or deployment manifest mismatch")
    check(receipt, record, receipt["checksumsSha256"])
    print("All protected approval references match this final release")


if __name__ == "__main__":
    main()
