"""Enforce repository POM conventions without rewriting module files."""

import argparse
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from resolve_change_base import resolve

ROOT = Path(__file__).resolve().parents[2]
NS = {"m": "http://maven.apache.org/POM/4.0.0"}
EXCLUDED_BOM_ARTIFACTS = {"lucidx", "lucidx-parent", "lucidx-dependencies", "lucidx-quality"}
STALE_DESCRIPTION = re.compile(
    r"\bBoot\s+3\.\d+|\bS\d+-\d+\b|\u98ce\u9669\u95f8\u95e8|\u9636\u6bb5\s*\d+",
    re.IGNORECASE,
)
TEST_SCOPES = {"test"}


def _is_ignored(path: Path) -> bool:
    return any(part.startswith(".") or part in {"node_modules", "target"} for part in path.parts)


def _pom_paths(root: Path, base: str | None) -> list[Path]:
    base = resolve(root, base)

    if base is None:
        return sorted(
            path.relative_to(root) for path in root.rglob("pom.xml") if not _is_ignored(path.relative_to(root))
        )

    changed = subprocess.run(
        ["git", "diff", "--name-only", "--diff-filter=ACMRT", base, "--"],
        cwd=root,
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
    ).stdout.splitlines()
    untracked = subprocess.run(
        ["git", "ls-files", "--others", "--exclude-standard"],
        cwd=root,
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
    ).stdout.splitlines()
    return sorted({Path(name) for name in [*changed, *untracked] if Path(name).name == "pom.xml"})


def _text(element: ET.Element, path: str, default: str = "") -> str:
    return element.findtext(path, default=default, namespaces=NS)


def _is_bom_import(dependency: ET.Element) -> bool:
    return (
        _text(dependency, "m:groupId") == "com.lucidx"
        and _text(dependency, "m:artifactId") == "lucidx-dependencies"
        and _text(dependency, "m:type", "jar") == "pom"
        and _text(dependency, "m:scope", "compile") == "import"
    )


def _check_dependency_list(document: ET.Element, label: str, path: str) -> list[str]:
    problems: list[str] = []
    seen_test = False
    for dependency in document.findall(path, NS):
        group = _text(dependency, "m:groupId")
        dependency_artifact = _text(dependency, "m:artifactId")
        version = _text(dependency, "m:version")
        scope = _text(dependency, "m:scope", "compile")
        if version:
            problems.append(f"{label}: direct dependency version is not allowed: {group}:{dependency_artifact}")
        if scope in TEST_SCOPES:
            seen_test = True
        elif seen_test and scope in {"compile", "runtime", "provided"}:
            problems.append(
                f"{label}: dependency scope order places {scope} dependency after test: {group}:{dependency_artifact}"
            )
    return problems


def check(root: Path, base: str | None = None) -> list[str]:
    problems: list[str] = []
    for relative in _pom_paths(root, base):
        label = relative.as_posix()
        try:
            document = ET.parse(root / relative).getroot()
        except (ET.ParseError, OSError) as failure:
            problems.append(f"{label}: invalid POM: {failure}")
            continue

        artifact = _text(document, "m:artifactId")
        description = " ".join(_text(document, "m:description").split())
        if STALE_DESCRIPTION.search(description):
            problems.append(f"{label}: stale description contains historical phase or version text")

        if artifact not in EXCLUDED_BOM_ARTIFACTS:
            imports_bom = any(
                _text(dependency, "m:groupId") == "com.lucidx"
                and _text(dependency, "m:artifactId") == "lucidx-dependencies"
                and _text(dependency, "m:type", "jar") == "pom"
                and _text(dependency, "m:scope", "compile") == "import"
                for dependency in document.findall("m:dependencyManagement/m:dependencies/m:dependency", NS)
            )
            if not imports_bom:
                problems.append(f"{label}: missing lucidx-dependencies BOM import")

        problems.extend(_check_dependency_list(document, label, "m:dependencies/m:dependency"))
        for profile in document.findall("m:profiles/m:profile", NS):
            profile_name = _text(profile, "m:id", "unnamed")
            problems.extend(
                _check_dependency_list(
                    document,
                    f"{label} [profile {profile_name}]",
                    "m:profiles/m:profile/m:dependencies/m:dependency",
                )
            )

        if artifact != "lucidx-dependencies":
            for dependency in document.findall("m:dependencyManagement/m:dependencies/m:dependency", NS):
                if _is_bom_import(dependency):
                    continue
                if _text(dependency, "m:version"):
                    problems.append(
                        f"{label}: dependencyManagement version is not allowed outside lucidx-dependencies: "
                        f"{_text(dependency, 'm:groupId')}:{_text(dependency, 'm:artifactId')}"
                    )
    return problems


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--base", help="Only check POM files changed from this Git revision")
    arguments = parser.parse_args()
    problems = check(arguments.root, arguments.base)
    print("\n".join(problems) if problems else "POM style checks passed")
    sys.exit(bool(problems))


if __name__ == "__main__":
    main()
