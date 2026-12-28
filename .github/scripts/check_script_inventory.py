"""Ensure deployment scripts are documented in the script directory README."""

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
IGNORED_PARTS = {".git", "__pycache__", "dist", "node_modules", "target"}
SCRIPT_TOKEN = re.compile(r"`([^`\r\n]+\.(?:py|ps1))`")


def check(root: Path) -> list[str]:
    scripts = root / "lucidx-deploy/scripts"
    readme = scripts / "README.md"
    if not scripts.is_dir():
        return [f"script directory missing: {scripts.relative_to(root).as_posix()}"]
    if not readme.is_file():
        return [f"script README missing: {readme.relative_to(root).as_posix()}"]

    content = readme.read_text(encoding="utf-8")
    actual = {
        path.relative_to(scripts).as_posix()
        for path in scripts.rglob("*")
        if path.is_file()
        and path.suffix in {".py", ".ps1"}
        and not any(part in IGNORED_PARTS for part in path.relative_to(scripts).parts)
    }
    documented = {token.removeprefix("./") for token in SCRIPT_TOKEN.findall(content)}
    problems = [
        f"{(scripts / name).relative_to(root).as_posix()}: script is not documented in "
        f"{readme.relative_to(root).as_posix()}"
        for name in sorted(actual - documented)
    ]
    problems.extend(
        f"{readme.relative_to(root).as_posix()}: documented script does not exist: {name}"
        for name in sorted(documented - actual)
    )
    return problems


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    arguments = parser.parse_args()
    problems = check(arguments.root)
    print("\n".join(problems) if problems else "Deployment script inventory checks passed")
    sys.exit(bool(problems))


if __name__ == "__main__":
    main()
