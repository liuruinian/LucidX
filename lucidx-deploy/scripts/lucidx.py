"""Canonical cross-platform entry point for LucidX deployment tools."""

import argparse
import runpy
import sys
from pathlib import Path

COMMANDS = {
    "stack": ("run_local_stack.py", ()),
    "quickstart": ("quickstart.py", ()),
    "images": ("quickstart.py", ("images",)),
    "build": ("build_images.py", ()),
    "cloud": ("cloud.py", ()),
    "nacos": ("ops_nacos.py", ()),
    "archive": ("pg_archive.py", ()),
    "prepare-extensions": ("prepare_extensions.py", ()),
    "rehearse-recovery": ("rehearse_recovery.py", ()),
    "verify-production": ("verify_production.py", ()),
    "extensions": ("verify_extensions.py", ()),
    "extension-edge": ("verify_extension_edge.py", ()),
}


def dispatch(command: str, arguments: list[str]) -> None:
    script, prefix = COMMANDS[command]
    script_path = Path(__file__).with_name(script)
    previous_argv = sys.argv
    sys.argv = [str(script_path), *prefix, *arguments]
    try:
        runpy.run_path(str(script_path), run_name="__main__")
    finally:
        sys.argv = previous_argv


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=COMMANDS)
    parser.add_argument("arguments", nargs=argparse.REMAINDER)
    arguments = parser.parse_args()
    dispatch(arguments.command, arguments.arguments)


if __name__ == "__main__":
    main()
