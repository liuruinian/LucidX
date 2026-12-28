"""Enforce YAML style, parsing, key order, and Nacos environment contracts."""

import argparse
import re
import sys
from pathlib import Path
from typing import Any

import yaml
from yaml.constructor import ConstructorError

ROOT = Path(__file__).resolve().parents[2]
MAX_LINE_LENGTH = 140
TOP_LEVEL_ORDER = ("server", "spring", "management", "mybatis-plus", "lucidx", "logging")
PLACEHOLDER = re.compile(r"\$\{([A-Z][A-Z0-9_]*)(?::[^}]*)?\}")
CATALOG_DECLARATION = re.compile(
    r'(?:variable|required|secret|productionSecret|productionRequired|masterKey)\("([A-Z][A-Z0-9_]*)"'
)


class UniqueKeyLoader(yaml.SafeLoader):
    """Safe loader that rejects duplicate explicit keys but permits merge overrides."""


def _construct_mapping(loader: UniqueKeyLoader, node: yaml.MappingNode, deep: bool = False) -> dict[Any, Any]:
    seen: set[Any] = set()
    merge_keys = 0
    for key_node, _ in node.value:
        if key_node.tag == "tag:yaml.org,2002:merge":
            merge_keys += 1
            if merge_keys > 1:
                raise ConstructorError(
                    "while constructing a mapping",
                    node.start_mark,
                    "duplicate merge key",
                    key_node.start_mark,
                )
            continue
        key = loader.construct_object(key_node, deep=deep)
        try:
            duplicate = key in seen
            seen.add(key)
        except TypeError as failure:
            raise ConstructorError(
                "while constructing a mapping",
                node.start_mark,
                "found an unhashable key",
                key_node.start_mark,
            ) from failure
        if duplicate:
            raise ConstructorError(
                "while constructing a mapping",
                node.start_mark,
                f"duplicate key {key!r}",
                key_node.start_mark,
            )
    loader.flatten_mapping(node)
    return yaml.SafeLoader.construct_mapping(loader, node, deep=deep)


UniqueKeyLoader.add_constructor(
    yaml.resolver.BaseResolver.DEFAULT_MAPPING_TAG,
    _construct_mapping,
)


def _is_ignored(path: Path) -> bool:
    return any(part.startswith(".") or part in {"node_modules", "target"} for part in path.parts)


def _yaml_paths(root: Path) -> list[Path]:
    return sorted(
        {
            path.relative_to(root)
            for pattern in ("*.yml", "*.yaml")
            for path in root.rglob(pattern)
            if not _is_ignored(path.relative_to(root))
        }
    )


def _is_ordered_config(relative: Path) -> bool:
    path = relative.as_posix()
    return (
        path.startswith("lucidx-services/") and path.endswith("/src/main/resources/application.yaml")
    ) or path.startswith("lucidx-deploy/nacos/config/")


def _is_nacos_config(relative: Path) -> bool:
    return relative.as_posix().startswith("lucidx-deploy/nacos/config/")


def _check_key_order(document: Any, label: str) -> list[str]:
    if not isinstance(document, dict):
        return []
    known = [key for key in document if key in TOP_LEVEL_ORDER]
    expected = sorted(known, key=TOP_LEVEL_ORDER.index)
    if known != expected:
        return [f"{label}: top-level key order must be {' -> '.join(TOP_LEVEL_ORDER)}"]
    return []


def _catalog_variables(root: Path) -> set[str]:
    catalog = root / "lucidx-tooling/lucidx-config-toolkit/src/main/java/com/lucidx/toolkit/ConfigCatalog.java"
    if not catalog.is_file():
        return set()
    return set(CATALOG_DECLARATION.findall(_strip_java_comments(catalog.read_text(encoding="utf-8"))))


def _iter_strings(value: Any):
    if isinstance(value, str):
        yield value
    elif isinstance(value, dict):
        for key, item in value.items():
            yield from _iter_strings(key)
            yield from _iter_strings(item)
    elif isinstance(value, list):
        for item in value:
            yield from _iter_strings(item)


def _check_nacos_catalog(root: Path, relative: Path, documents: list[Any]) -> list[str]:
    placeholders = {
        match for document in documents for value in _iter_strings(document) for match in PLACEHOLDER.findall(value)
    }
    if not placeholders:
        return []
    declared = _catalog_variables(root)
    missing = sorted(placeholders - declared)
    if not missing:
        return []
    return [f"{relative.as_posix()}: Nacos environment variables missing from ConfigCatalog: {', '.join(missing)}"]


def _strip_java_comments(text: str) -> str:
    output: list[str] = []
    state = "normal"
    index = 0
    while index < len(text):
        current = text[index]
        next_character = text[index + 1] if index + 1 < len(text) else ""
        if state == "line":
            if current == "\n":
                state = "normal"
                output.append(current)
            index += 1
            continue
        if state == "block":
            if current == "*" and next_character == "/":
                state = "normal"
                index += 2
            else:
                index += 1
            continue
        if state in {"string", "char"}:
            output.append(current)
            if current == "\\" and next_character:
                output.append(next_character)
                index += 2
                continue
            if (state == "string" and current == '"') or (state == "char" and current == "'"):
                state = "normal"
            index += 1
            continue
        if current == "/" and next_character == "/":
            state = "line"
            index += 2
            continue
        if current == "/" and next_character == "*":
            state = "block"
            index += 2
            continue
        if current == '"':
            state = "string"
        elif current == "'":
            state = "char"
        output.append(current)
        index += 1
    return "".join(output)


def _yaml_error_message(failure: yaml.YAMLError) -> str:
    problem = getattr(failure, "problem", None) or failure.__class__.__name__
    mark = getattr(failure, "problem_mark", None)
    if mark is None:
        return problem
    return f"{problem} at line {mark.line + 1}, column {mark.column + 1}"


def check(root: Path) -> list[str]:
    problems: list[str] = []
    for relative in _yaml_paths(root):
        label = relative.as_posix()
        try:
            text = (root / relative).read_text(encoding="utf-8")
        except (OSError, UnicodeError) as failure:
            problems.append(f"{label}: unable to read UTF-8 YAML: {failure}")
            continue

        for line_number, line in enumerate(text.splitlines(), 1):
            indentation = line[: len(line) - len(line.lstrip(" \t"))]
            if "\t" in indentation:
                problems.append(f"{label}:{line_number}: tab indentation is not allowed")
            if len(line) > MAX_LINE_LENGTH:
                problems.append(f"{label}:{line_number}: line length {len(line)} exceeds {MAX_LINE_LENGTH}")

        try:
            documents = list(yaml.load_all(text, Loader=UniqueKeyLoader))
        except yaml.YAMLError as failure:
            problems.append(f"{label}: invalid YAML: {_yaml_error_message(failure)}")
            continue

        if _is_ordered_config(relative):
            for document in documents:
                problems.extend(_check_key_order(document, label))
        if _is_nacos_config(relative):
            problems.extend(_check_nacos_catalog(root, relative, documents))
    return problems


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    arguments = parser.parse_args()
    problems = check(arguments.root)
    print("\n".join(problems) if problems else "YAML style and contract checks passed")
    sys.exit(bool(problems))


if __name__ == "__main__":
    main()
