"""Tests for deterministic CI change-base resolution."""

import subprocess
import tempfile
import unittest
from pathlib import Path

from resolve_change_base import resolve


def git(root: Path, *arguments: str) -> str:
    return subprocess.run(
        ["git", *arguments],
        cwd=root,
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
    ).stdout.strip()


def initialize(root: Path, branch: str = "main") -> None:
    git(root, "init", "-q", "-b", branch)
    git(root, "config", "user.email", "test@example.invalid")
    git(root, "config", "user.name", "Test")


class ResolveChangeBaseTest(unittest.TestCase):
    def test_requested_nonzero_base_is_returned(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            initialize(root)
            git(root, "commit", "--allow-empty", "-qm", "baseline")

            self.assertEqual("abc123", resolve(root, "abc123"))

    def test_zero_base_uses_merge_base_with_default_branch(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            initialize(root)
            git(root, "commit", "--allow-empty", "-qm", "baseline")
            baseline = git(root, "rev-parse", "HEAD")
            git(root, "switch", "-qc", "feature")
            git(root, "commit", "--allow-empty", "-qm", "feature one")
            git(root, "commit", "--allow-empty", "-qm", "feature two")

            self.assertEqual(baseline, resolve(root, "0" * 40))

    def test_missing_default_branch_returns_none(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            initialize(root, branch="feature")
            git(root, "commit", "--allow-empty", "-qm", "root")

            self.assertIsNone(resolve(root, "0" * 40))

    def test_manual_default_branch_uses_parent(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            initialize(root)
            git(root, "commit", "--allow-empty", "-qm", "baseline")
            baseline = git(root, "rev-parse", "HEAD")
            git(root, "commit", "--allow-empty", "-qm", "current")

            self.assertEqual(baseline, resolve(root, ""))


if __name__ == "__main__":
    unittest.main()
