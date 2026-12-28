"""Tests for the canonical LucidX deployment CLI dispatcher."""

import sys
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "lucidx-deploy/scripts"))

import lucidx


class LucidxCliTest(unittest.TestCase):
    def test_images_command_prepends_action_and_preserves_arguments(self):
        captured = {}

        def fake_run(path, run_name):
            captured["path"] = path
            captured["run_name"] = run_name
            captured["argv"] = list(sys.argv)

        with patch.object(lucidx.runpy, "run_path", side_effect=fake_run):
            lucidx.dispatch("images", ["--tag", "rc-1", "--registry", "example"])

        self.assertEqual(Path(lucidx.__file__).with_name("quickstart.py"), Path(captured["path"]))
        self.assertEqual("__main__", captured["run_name"])
        self.assertEqual(["images", "--tag", "rc-1", "--registry", "example"], captured["argv"][1:])

    def test_stack_command_preserves_arguments(self):
        captured = {}

        def fake_run(path, run_name):
            captured["argv"] = list(sys.argv)

        with patch.object(lucidx.runpy, "run_path", side_effect=fake_run):
            lucidx.dispatch("stack", ["smoke", "--redis", "single"])

        self.assertEqual(["smoke", "--redis", "single"], captured["argv"][1:])

    def test_unknown_command_is_rejected(self):
        with self.assertRaises(KeyError):
            lucidx.dispatch("unknown", [])

    def test_archive_command_preserves_arguments(self):
        captured = {}

        def fake_run(path, run_name):
            captured["path"] = Path(path)
            captured["argv"] = list(sys.argv)

        with patch.object(lucidx.runpy, "run_path", side_effect=fake_run):
            lucidx.dispatch("archive", ["plan", "--snapshot", "example.json"])

        self.assertEqual(Path(lucidx.__file__).with_name("pg_archive.py"), captured["path"])
        self.assertEqual(["plan", "--snapshot", "example.json"], captured["argv"][1:])


if __name__ == "__main__":
    unittest.main()
