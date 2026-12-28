"""Tests for deployment script inventory documentation."""

import tempfile
import unittest
from pathlib import Path

from check_script_inventory import check


class ScriptInventoryCheckTest(unittest.TestCase):
    def test_missing_readme_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "lucidx-deploy/scripts").mkdir(parents=True)
            (root / "lucidx-deploy/scripts/tool.py").write_text("print('tool')\n", encoding="utf-8")

            problems = check(root)

        self.assertTrue(any("README.md" in problem for problem in problems))

    def test_unlisted_script_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            scripts = root / "lucidx-deploy/scripts"
            scripts.mkdir(parents=True)
            (scripts / "README.md").write_text("# Scripts\n", encoding="utf-8")
            (scripts / "tool.py").write_text("print('tool')\n", encoding="utf-8")

            problems = check(root)

        self.assertTrue(any("tool.py" in problem for problem in problems))

    def test_listed_scripts_pass(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            scripts = root / "lucidx-deploy/scripts"
            scripts.mkdir(parents=True)
            (scripts / "README.md").write_text("# Scripts\n\n| `tool.py` | tool |\n", encoding="utf-8")
            (scripts / "tool.py").write_text("print('tool')\n", encoding="utf-8")
            (scripts / "wrapper.ps1").write_text("Write-Host 'tool'\n", encoding="utf-8")
            (scripts / "README.md").write_text(
                "# Scripts\n\n| `tool.py` | tool |\n| `wrapper.ps1` | wrapper |\n",
                encoding="utf-8",
            )

            self.assertEqual([], check(root))

    def test_substring_collision_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            scripts = root / "lucidx-deploy/scripts"
            scripts.mkdir(parents=True)
            (scripts / "README.md").write_text("# Scripts\n\n| `lucidx.py` | cli |\n", encoding="utf-8")
            (scripts / "idx.py").write_text("pass\n", encoding="utf-8")

            problems = check(root)

        self.assertTrue(any("idx.py" in problem for problem in problems))

    def test_nested_script_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            scripts = root / "lucidx-deploy/scripts"
            scripts.mkdir(parents=True)
            (scripts / "README.md").write_text("# Scripts\n", encoding="utf-8")
            nested = scripts / "nested"
            nested.mkdir()
            (nested / "tool.py").write_text("pass\n", encoding="utf-8")

            problems = check(root)

        self.assertTrue(any("nested/tool.py" in problem for problem in problems))

    def test_stale_documented_script_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            scripts = root / "lucidx-deploy/scripts"
            scripts.mkdir(parents=True)
            (scripts / "README.md").write_text("# Scripts\n\n| `old.py` | old |\n", encoding="utf-8")

            problems = check(root)

        self.assertTrue(any("old.py" in problem for problem in problems))

    def test_nested_and_cache_scripts_are_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            scripts = root / "lucidx-deploy/scripts"
            scripts.mkdir(parents=True)
            (scripts / "README.md").write_text("# Scripts\n", encoding="utf-8")
            nested = scripts / "__pycache__"
            nested.mkdir()
            (nested / "cached.py").write_text("pass\n", encoding="utf-8")

            self.assertEqual([], check(root))


if __name__ == "__main__":
    unittest.main()
