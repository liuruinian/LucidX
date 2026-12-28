"""Enforce locked, integrity-checked dependency installation for repository tooling."""

import argparse
import json
import re
import sys
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parents[2]
INTEGRITY = re.compile(r"^(?:sha512|sha256)-[A-Za-z0-9+/]+={0,2}$")
NPM_INSTALL = re.compile(r"\bnpm\s+(?:install|i)\b")
POWERSHELL_INSTALL = re.compile(r"\b(?:Install|Save)-Module\s+PSScriptAnalyzer\b", re.IGNORECASE)
PYTHON_REQUIREMENT = re.compile(r"^([A-Za-z0-9][A-Za-z0-9_.-]*)==([^\s;\\]+)$")
PYTHON_HASH = re.compile(r"--hash=sha256:([a-f0-9]{64})")
SHA256 = re.compile(r"^[a-f0-9]{64}$")
DEPENDENCY_FIELDS = ("dependencies", "devDependencies", "optionalDependencies", "peerDependencies")


def _load_json(path: Path) -> dict:
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as failure:
        raise ValueError(f"{path.name}: invalid JSON: {failure}") from failure
    if not isinstance(value, dict):
        raise ValueError(f"{path.name}: expected a JSON object")
    return value


def _dependency_map(document: dict, field: str) -> dict:
    value = document.get(field, {})
    if value is None:
        return {}
    if not isinstance(value, dict):
        raise ValueError(f"{field}: expected an object")
    return value


def validate_npm_lock(root: Path) -> None:
    frontend = root / "lucidx-fe"
    package = _load_json(frontend / "package.json")
    lock = _load_json(frontend / "package-lock.json")
    if lock.get("lockfileVersion") != 3:
        raise ValueError("package-lock.json: lockfileVersion must be 3")
    packages = lock.get("packages")
    if not isinstance(packages, dict) or "" not in packages:
        raise ValueError("package-lock.json: missing root package entry")

    locked_root = packages[""]
    for field in ("name", "version"):
        if package.get(field) != locked_root.get(field):
            raise ValueError(f"package-lock.json: root {field} drift")
    for field in DEPENDENCY_FIELDS:
        if _dependency_map(package, field) != _dependency_map(locked_root, field):
            raise ValueError(f"package-lock.json: root {field} drift")

    npmrc = frontend / ".npmrc"
    try:
        settings = npmrc.read_text(encoding="utf-8").splitlines()
    except OSError as failure:
        raise ValueError(".npmrc: missing or unreadable") from failure
    if not any(line.strip() == "ignore-scripts=true" for line in settings):
        raise ValueError(".npmrc: ignore-scripts=true is required")

    for name, metadata in packages.items():
        if not name:
            continue
        if not isinstance(metadata, dict):
            raise ValueError(f"package-lock.json: invalid package entry: {name}")
        if metadata.get("link"):
            raise ValueError(f"package-lock.json: linked package is not allowed: {name}")
        resolved = metadata.get("resolved")
        if not isinstance(resolved, str) or not resolved.startswith("https://"):
            raise ValueError(f"package-lock.json: package resolved must use HTTPS: {name}")
        integrity = metadata.get("integrity")
        if not isinstance(integrity, str) or not INTEGRITY.fullmatch(integrity):
            raise ValueError(f"package-lock.json: package integrity is missing or invalid: {name}")


def _python_entries(path: Path) -> list[tuple[str, str, int]]:
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except OSError as failure:
        raise ValueError(f"{path.name}: missing or unreadable") from failure
    entries: list[tuple[str, str, int]] = []
    pending = ""
    start = 0
    for number, line in enumerate(lines, 1):
        content = line.strip()
        if not pending and (not content or content.startswith("#") or content.startswith("--")):
            continue
        if not pending:
            start = number
        pending += (" " if pending else "") + content.rstrip("\\").strip()
        if content.endswith("\\"):
            continue
        match = PYTHON_REQUIREMENT.fullmatch(pending.split(" --hash=", 1)[0].strip())
        if not match:
            raise ValueError(f"{path.name}:{start}: requirement must use an exact name==version pin")
        entries.append((match.group(1), match.group(2), start))
        pending = ""
    if pending:
        raise ValueError(f"{path.name}:{start}: unfinished requirement continuation")
    return entries


def _normalize_python_name(name: str) -> str:
    return re.sub(r"[-_.]+", "-", name).lower()


def validate_python_lock(root: Path) -> None:
    github = root / ".github"
    direct = _python_entries(github / "requirements.in")
    locked = _python_entries(github / "requirements.txt")
    if not direct:
        raise ValueError("requirements.in: no direct requirements found")
    locked_versions = {_normalize_python_name(name): version for name, version, _ in locked}
    for name, version, line in direct:
        if locked_versions.get(_normalize_python_name(name)) != version:
            raise ValueError(f"requirements.txt:{line}: direct dependency drift for {name}=={version}")

    try:
        raw = (github / "requirements.txt").read_text(encoding="utf-8")
    except OSError as failure:
        raise ValueError("requirements.txt: missing or unreadable") from failure
    blocks = re.split(r"\n(?=[A-Za-z0-9][A-Za-z0-9_.-]*==)", raw)
    for block in blocks:
        content = "\n".join(line for line in block.splitlines() if not line.lstrip().startswith("#"))
        if not content.strip():
            continue
        if not PYTHON_HASH.search(content):
            raise ValueError("requirements.txt: every locked requirement must include a SHA-256 hash")


def validate_powershell_manifest(root: Path) -> None:
    path = root / ".github/powershell/PSScriptAnalyzer-1.24.0.sha256"
    installer = root / ".github/powershell/Install-PSScriptAnalyzer.ps1"
    if not installer.is_file():
        raise ValueError("PSScriptAnalyzer hash installer is missing")
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except OSError as failure:
        raise ValueError("PSScriptAnalyzer hash manifest: missing or unreadable") from failure
    seen: set[str] = set()
    for number, line in enumerate(lines, 1):
        if not line.strip():
            continue
        match = re.fullmatch(r"([a-f0-9]{64})  (.+)", line)
        if not match:
            raise ValueError(f"PSScriptAnalyzer hash manifest:{number}: invalid entry")
        relative = match.group(2)
        parsed = PurePosixPath(relative)
        if parsed.is_absolute() or ".." in parsed.parts or "\\" in relative or relative in seen:
            raise ValueError(f"PSScriptAnalyzer hash manifest:{number}: unsafe or duplicate path")
        seen.add(relative)
    if not seen:
        raise ValueError("PSScriptAnalyzer hash manifest: no entries")


def validate_workflows(root: Path) -> None:
    workflows = root / ".github/workflows"
    for path in sorted(workflows.glob("*.yml")):
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            content = line.split("#", 1)[0]
            if NPM_INSTALL.search(content):
                raise ValueError(f"{path.relative_to(root).as_posix()}:{number}: use npm ci with package-lock.json")
            if POWERSHELL_INSTALL.search(content):
                raise ValueError(
                    f"{path.relative_to(root).as_posix()}:{number}: use the verified PSScriptAnalyzer installer"
                )
            if "pip install" in content and ".github/requirements.txt" in content and "--require-hashes" not in content:
                raise ValueError(
                    f"{path.relative_to(root).as_posix()}:{number}: Python requirements require --require-hashes"
                )


def check(root: Path) -> None:
    validate_npm_lock(root)
    validate_python_lock(root)
    validate_powershell_manifest(root)
    validate_workflows(root)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    arguments = parser.parse_args()
    try:
        check(arguments.root)
    except ValueError as failure:
        print(f"Dependency lock check failed: {failure}", file=sys.stderr)
        sys.exit(1)
    print("Dependency lock and integrity checks passed")


if __name__ == "__main__":
    main()
