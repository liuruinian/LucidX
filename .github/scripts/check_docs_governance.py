"""Enforce plan metadata, script ownership, and local Markdown links."""

import argparse
import re
import subprocess
import sys
from pathlib import Path
from urllib.parse import unquote

from resolve_change_base import resolve

ROOT = Path(__file__).resolve().parents[2]
PLAN_FIELDS = ("Status", "Owner", "Created", "Updated", "Spec")
ACTIVE_STATUSES = {"active", "in progress", "draft"}
SCRIPT_READMES = (".github/scripts/README.md", "lucidx-deploy/scripts/README.md")
MARKDOWN_LINK = re.compile(r"\[[^\]]*\]\(([^)]+)\)")
IGNORED_PARTS = {".git", ".qoder", ".superpowers", ".tmp", "dist", "node_modules", "target"}


def _is_ignored(path: Path) -> bool:
    return any(part in IGNORED_PARTS for part in path.parts)


def _markdown_paths(root: Path, base: str | None) -> list[Path]:
    baseline = resolve(root, base)
    if baseline is None:
        return sorted(path.relative_to(root) for path in root.rglob("*.md") if not _is_ignored(path.relative_to(root)))

    changed = subprocess.run(
        ["git", "diff", "--name-only", "-z", "--diff-filter=ACMRT", baseline, "--", "*.md"],
        cwd=root,
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
    ).stdout.split("\0")
    untracked = subprocess.run(
        ["git", "ls-files", "--others", "--exclude-standard", "-z", "--", "*.md"],
        cwd=root,
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
    ).stdout.split("\0")
    return sorted({Path(name) for name in [*changed, *untracked] if name and Path(name).suffix == ".md"})


def _has_field(text: str, field: str) -> bool:
    return re.search(rf"(?im)^\s*(?:\*\*)?{re.escape(field)}:(?:\*\*)?\s*\S+", text) is not None


def _field_value(text: str, field: str) -> str | None:
    match = re.search(rf"(?im)^\s*(?:\*\*)?{re.escape(field)}:(?:\*\*)?\s*([^\r\n]+)", text)
    return match.group(1).strip() if match else None


def _local_link_problems(root: Path, relative: Path, text: str) -> list[str]:
    problems: list[str] = []
    path = root / relative
    for raw_target in MARKDOWN_LINK.findall(text):
        target = raw_target.strip().split()[0].strip("<>")
        if target.startswith(("#", "/", "http://", "https://", "mailto:")):
            continue
        target = unquote(target.split("#", 1)[0].split("?", 1)[0])
        if not target:
            continue
        if not (path.parent / target).resolve().exists():
            problems.append(f"{relative.as_posix()}: local link target does not exist: {target}")
    return problems


def check(root: Path, base: str | None = None) -> list[str]:
    problems: list[str] = []
    for relative in _markdown_paths(root, base):
        label = relative.as_posix()
        try:
            text = (root / relative).read_text(encoding="utf-8")
        except (OSError, UnicodeError) as failure:
            problems.append(f"{label}: unable to read UTF-8 Markdown: {failure}")
            continue

        if "plans" in relative.parts and "archive" not in relative.parts:
            for field in PLAN_FIELDS:
                if not _has_field(text, field):
                    problems.append(f"{label}: plan metadata missing {field}")
            status = (_field_value(text, "Status") or "").lower()
            if status and status not in ACTIVE_STATUSES:
                problems.append(f"{label}: completed or unsupported plan status must be archived: {status}")
        if label in SCRIPT_READMES and not _has_field(text, "Owner"):
            problems.append(f"{label}: script README missing Owner")
        problems.extend(_local_link_problems(root, relative, text))
    return problems


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--base", help="Only check Markdown files changed from this Git revision")
    parser.add_argument("--all", action="store_true", help="Check the complete Markdown link graph")
    arguments = parser.parse_args()
    problems = check(arguments.root, None if arguments.all else arguments.base)
    print("\n".join(problems) if problems else "Documentation governance checks passed")
    sys.exit(bool(problems))


if __name__ == "__main__":
    main()
