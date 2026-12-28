"""Exercise the workspace cleanup entry point against an isolated directory."""

import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from check_build_policy import DEFAULT_ROOT


class CleanWorkspaceTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.executable = shutil.which("pwsh") or shutil.which("powershell")
        if cls.executable is None:
            raise unittest.SkipTest("PowerShell is required")
        cls.script = DEFAULT_ROOT / "lucidx-deploy/scripts/Clean-LxWorkspace.ps1"

    def run_script(self, root, *args):
        return subprocess.run(
            [self.executable, "-NoProfile", "-NonInteractive", "-File", str(self.script), "-Root", str(root), *args],
            cwd=root,
            capture_output=True,
            text=True,
            timeout=30,
            encoding="utf-8",
            errors="replace",
            check=False,
        )

    def make_tree(self, root):
        generated = [
            ".tmp/run.log",
            "lucidx-services/lucidx-system/target/app.jar",
            "lucidx-fe/dist/index.html",
            "lucidx-fe/test-results/result.txt",
            "lucidx-fe/playwright-report/index.html",
            ".github/scripts/__pycache__/module.pyc",
        ]
        preserved = [
            ".idea/workspace.xml",
            ".qoder/session.json",
            ".superpowers/sdd/progress.md",
            "lucidx-fe/node_modules/package/index.js",
            "data/storage/object.bin",
            "lucidx-deploy/.env",
            "lucidx-services/lucidx-system/src/main/java/App.java",
        ]
        for relative in generated + preserved:
            path = root / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("fixture", encoding="utf-8")
        return generated, preserved

    def test_preview_lists_generated_artifacts_without_deleting(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            generated, preserved = self.make_tree(root)

            result = self.run_script(root)

            self.assertEqual(0, result.returncode, result.stdout + result.stderr)
            self.assertIn("PREVIEW", result.stdout)
            self.assertIn(".tmp", result.stdout)
            self.assertIn("target", result.stdout)
            for relative in generated + preserved:
                self.assertTrue((root / relative).exists(), relative)

    def test_apply_removes_only_allowlisted_artifacts(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            generated, preserved = self.make_tree(root)

            result = self.run_script(root, "-Apply")

            self.assertEqual(0, result.returncode, result.stdout + result.stderr)
            self.assertIn("REMOVED", result.stdout)
            for relative in generated:
                self.assertFalse((root / relative).exists(), relative)
            for relative in preserved:
                self.assertTrue((root / relative).exists(), relative)

    def test_rejects_filesystem_root(self):
        root = Path(os.path.abspath(os.sep))
        result = self.run_script(root, "-Apply")
        self.assertNotEqual(0, result.returncode)
        self.assertIn("Refusing", result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
