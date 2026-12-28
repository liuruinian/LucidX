"""Validate pinned supply-chain tooling, protected delivery wiring and optional release evidence."""

import argparse
import json
import re
import shutil
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "lucidx-deploy/release"))
sys.path.insert(0, str(ROOT / "lucidx-deploy/scripts"))
import bundle  # noqa: E402
import verify_local  # noqa: E402

EXPECTED_TOOLS = {
    "syft": "v1.58.0",
    "grype": "v0.124.0",
    "trivy": "v0.77.0",
    "actionlint": "v1.7.12",
}
DELIVERY_ORDER = (
    "install-supply.sh",
    "grype db update",
    "trivy image --download-db-only",
    "trivy image --download-java-db-only",
    "quickstart.py images",
    "delivery.py --commercial",
    "registry.py",
)


def validate_installer(root: Path) -> None:
    path = root / ".github/scripts/install-supply.sh"
    try:
        text = path.read_text(encoding="utf-8")
    except OSError as failure:
        raise ValueError("Supply-chain tool installer is missing or unreadable") from failure
    logical = re.sub(r"\\\r?\n", " ", text)
    declarations = re.findall(r"(?m)^install_tool[ \t]+.*$", logical)
    entries = re.findall(r"(?m)^install_tool\s+([a-z0-9]+)\s+([0-9a-f]{64})\s+(\S+)\s*$", logical)
    if len(declarations) != len(EXPECTED_TOOLS) or len(entries) != len(EXPECTED_TOOLS):
        raise ValueError("Supply-chain tools must be explicitly pinned with SHA-256 hashes")
    pinned = {name: (digest, asset) for name, digest, asset in entries}
    if set(pinned) != set(EXPECTED_TOOLS):
        raise ValueError("Supply-chain tool set differs from the approved inventory")
    for name, version in EXPECTED_TOOLS.items():
        if version not in pinned[name][1]:
            raise ValueError(f"Supply-chain tool version is not pinned: {name}")
    if "sha256sum --check" not in text or "--proto '=https'" not in text or "--proto-redir '=https'" not in text:
        raise ValueError("Supply-chain downloads require HTTPS and SHA-256 verification")


def validate_workflow(root: Path) -> None:
    path = root / ".github/workflows/delivery.yml"
    try:
        raw = path.read_text(encoding="utf-8")
        workflow = yaml.safe_load(raw)
    except (OSError, yaml.YAMLError) as failure:
        raise ValueError("Protected delivery workflow is missing or invalid") from failure
    jobs = workflow.get("jobs", {})
    candidate = jobs.get("candidate", {})
    if candidate.get("environment") != "private-candidate":
        raise ValueError("Candidate packaging requires the protected private-candidate environment")
    if candidate.get("permissions", {}).get("packages") != "write":
        raise ValueError("Only the candidate job may publish private packages")
    runs = [step.get("run", "") for step in candidate.get("steps", [])]
    positions = []
    for command in DELIVERY_ORDER:
        position = next((index for index, run in enumerate(runs) if command in run), None)
        if position is None:
            raise ValueError(f"Protected delivery is missing the {command} gate")
        positions.append(position)
    if positions != sorted(positions):
        raise ValueError("Protected delivery gates are out of order")
    for stage in ("staging", "canary", "production"):
        job = jobs.get(stage, {})
        if job.get("environment") != stage:
            raise ValueError(f"Missing protected environment for {stage}")
        stage_runs = "\n".join(step.get("run", "") for step in job.get("steps", []))
        if "promote.py" not in stage_runs:
            raise ValueError(f"Missing digest-bound promotion for {stage}")
        if stage in {"canary", "production"} and "decision.py" not in stage_runs:
            raise ValueError(f"Missing independent approval gate for {stage}")
        if "packages" in job.get("permissions", {}):
            raise ValueError(f"Deployment job must not publish packages: {stage}")
    if "continue-on-error" in raw or "secrets: inherit" in raw:
        raise ValueError("Protected delivery must fail closed")


def validate_tools(*, require_tools: bool) -> None:
    if not require_tools:
        return
    missing = [name for name in EXPECTED_TOOLS if shutil.which(name) is None]
    if missing:
        raise ValueError("Required supply-chain tools are unavailable: " + ", ".join(missing))


def verify_artifacts(package: Path, evidence: Path) -> None:
    bundle.verify_sums(package)
    bundle.verify_sums(evidence)
    source = json.loads((package / "source.json").read_text(encoding="utf-8"))
    bundle.verify_source(package, source)
    verify_local.verify(package, evidence)


def check(
    root: Path, *, require_tools: bool = False, package: Path | None = None, evidence: Path | None = None
) -> None:
    validate_installer(root)
    validate_workflow(root)
    validate_tools(require_tools=require_tools)
    if bool(package) != bool(evidence):
        raise ValueError("Package and evidence must be provided together")
    if package is not None and evidence is not None:
        verify_artifacts(package, evidence)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--require-tools", action="store_true")
    parser.add_argument("--package", type=Path)
    parser.add_argument("--evidence", type=Path)
    arguments = parser.parse_args()
    try:
        check(
            arguments.root,
            require_tools=arguments.require_tools,
            package=arguments.package,
            evidence=arguments.evidence,
        )
    except (ValueError, OSError, json.JSONDecodeError) as failure:
        print(f"Supply-chain preflight failed: {failure}", file=sys.stderr)
        sys.exit(1)
    print("Supply-chain preflight passed")


if __name__ == "__main__":
    main()
