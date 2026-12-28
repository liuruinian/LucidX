"""Reject historical, AI-generated, and untracked Java comment markers."""

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HISTORICAL = re.compile(
    r"\bS\d+-\d+\b|\u98ce\u9669\u95f8\u95e8|Boot\s+[0-3](?:\.\d+)?",
    re.IGNORECASE | re.ASCII,
)
AI_MARKER = re.compile(
    r"AI\s*\u751f\u6210|AI-generated|Generated\s+by\s+(?:AI|ChatGPT|Copilot)|(?:ChatGPT|Copilot)\s*\u751f\u6210",
    re.IGNORECASE,
)
TODO_MARKER = re.compile(r"\b(?:TODO|FIXME)\b", re.IGNORECASE | re.ASCII)
TODO_TICKET = re.compile(
    r"\b(?:TODO|FIXME)\b\s*[:(]?\s*(?:[A-Z][A-Z0-9]+-\d+|#\d+)(?![A-Za-z0-9_])",
    re.IGNORECASE | re.ASCII,
)
UNICODE_DELIMITER = re.compile(r"\\u(?:0022|0027|002f|000a|000d)", re.IGNORECASE)


def _is_ignored(path: Path) -> bool:
    return any(part.startswith(".") or part in {"node_modules", "target"} for part in path.parts)


def _extract_comments(text: str) -> list[tuple[int, str]]:
    comments: list[tuple[int, str]] = []
    index = 0
    line = 1
    length = len(text)
    while index < length:
        if text.startswith("//", index):
            start = line
            end = index + 2
            while end < length and text[end] not in "\r\n":
                end += 1
            comments.append((start, text[index + 2 : end]))
            index = end
            continue
        if text.startswith("/*", index):
            start = line
            end = index + 2
            while end < length and not text.startswith("*/", end):
                if text[end] == "\n":
                    line += 1
                end += 1
            comments.append((start, text[index + 2 : end]))
            index = end + 2 if end < length else end
            continue
        if text.startswith('"""', index):
            index += 3
            while index < length:
                if text[index] == "\\":
                    if index + 1 < length and text[index + 1] == "\n":
                        line += 1
                    index += 2
                    continue
                if text.startswith('"""', index):
                    index += 3
                    break
                if text[index] == "\n":
                    line += 1
                index += 1
            continue
        if text[index] == '"':
            index += 1
            while index < length:
                if text[index] == "\\":
                    index += 2
                    continue
                if text[index] == '"':
                    index += 1
                    break
                if text[index] == "\n":
                    line += 1
                index += 1
            continue
        if text[index] == "'":
            index += 1
            while index < length:
                if text[index] == "\\":
                    index += 2
                    continue
                if text[index] == "'":
                    index += 1
                    break
                if text[index] == "\n":
                    line += 1
                index += 1
            continue
        if text[index] == "\n":
            line += 1
        index += 1
    return comments


def check(root: Path) -> list[str]:
    if not root.is_dir():
        raise ValueError(f"root is not a directory: {root}")
    problems: list[str] = []
    for path in sorted(root.rglob("*.java")):
        relative = path.relative_to(root)
        if _is_ignored(relative):
            continue
        try:
            text = path.read_text(encoding="utf-8")
        except (OSError, UnicodeError) as failure:
            problems.append(f"{relative.as_posix()}: unable to read UTF-8 Java: {failure}")
            continue
        unicode_escape = UNICODE_DELIMITER.search(text)
        if unicode_escape:
            line_number = text.count("\n", 0, unicode_escape.start()) + 1
            problems.append(
                f"{relative.as_posix()}:{line_number}: Unicode escape producing a Java delimiter is not allowed; "
                "use literal source syntax"
            )
            continue
        for start_line, comment in _extract_comments(text):
            for offset, comment_line in enumerate(comment.split("\n")):
                line_number = start_line + offset
                label = f"{relative.as_posix()}:{line_number}"
                if HISTORICAL.search(comment_line):
                    problems.append(f"{label}: historical phase or version marker is not allowed")
                if AI_MARKER.search(comment_line):
                    problems.append(f"{label}: AI generation marker is not allowed")
                for marker in TODO_MARKER.finditer(comment_line):
                    if not TODO_TICKET.match(comment_line, marker.start()):
                        problems.append(f"{label}: TODO/FIXME must reference a ticket")
                        break
    return problems


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    arguments = parser.parse_args()
    if not arguments.root.is_dir():
        parser.error(f"root is not a directory: {arguments.root}")
    problems = check(arguments.root)
    print("\n".join(problems) if problems else "Java comment hygiene checks passed")
    sys.exit(bool(problems))


if __name__ == "__main__":
    main()
