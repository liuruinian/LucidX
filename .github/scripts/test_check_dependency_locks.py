"""Tests for repository dependency lock and integrity gates."""

import json
import tempfile
import unittest
from pathlib import Path

import check_dependency_locks


class DependencyLockTest(unittest.TestCase):
    def write_frontend(
        self,
        root: Path,
        *,
        integrity: str | None = "sha512-AAAA",
        resolved="https://registry.npmjs.org/a/-/a-1.0.0.tgz",
    ):
        frontend = root / "lucidx-fe"
        frontend.mkdir()
        package = {
            "name": "lucidx-fe",
            "version": "1.0.0",
            "dependencies": {"a": "1.0.0"},
        }
        lock = {
            "name": "lucidx-fe",
            "version": "1.0.0",
            "lockfileVersion": 3,
            "packages": {
                "": package,
                "node_modules/a": {
                    "version": "1.0.0",
                    "resolved": resolved,
                },
            },
        }
        if integrity is not None:
            lock["packages"]["node_modules/a"]["integrity"] = integrity
        (frontend / "package.json").write_text(json.dumps(package), encoding="utf-8")
        (frontend / "package-lock.json").write_text(json.dumps(lock), encoding="utf-8")
        (frontend / ".npmrc").write_text("ignore-scripts=true\n", encoding="utf-8")
        return package, lock

    def test_accepts_locked_frontend_dependencies(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_frontend(root)
            check_dependency_locks.validate_npm_lock(root)

    def test_rejects_missing_integrity(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_frontend(root, integrity=None)
            with self.assertRaisesRegex(ValueError, "integrity"):
                check_dependency_locks.validate_npm_lock(root)

    def test_rejects_non_https_or_local_package_source(self):
        for resolved in ("http://registry.npmjs.org/a.tgz", "file:../a"):
            with self.subTest(resolved=resolved), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                self.write_frontend(root, resolved=resolved)
                with self.assertRaisesRegex(ValueError, "resolved"):
                    check_dependency_locks.validate_npm_lock(root)

    def test_rejects_root_dependency_drift(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            package, _ = self.write_frontend(root)
            package["dependencies"]["a"] = "2.0.0"
            (root / "lucidx-fe/package.json").write_text(json.dumps(package), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "drift"):
                check_dependency_locks.validate_npm_lock(root)

    def test_requires_disabled_lifecycle_scripts(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_frontend(root)
            (root / "lucidx-fe/.npmrc").write_text("", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "ignore-scripts"):
                check_dependency_locks.validate_npm_lock(root)

    def test_rejects_unlocked_workflow_install(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            workflows = root / ".github/workflows"
            workflows.mkdir(parents=True)
            (workflows / "ci.yml").write_text("steps:\n  - run: npm install\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "npm ci"):
                check_dependency_locks.validate_workflows(root)

    def write_python_lock(self, root: Path, *, hashed: bool = True):
        github = root / ".github"
        github.mkdir()
        (github / "requirements.in").write_text("PyYAML==6.0.3\nyamllint==1.38.0\n", encoding="utf-8")
        digest = "a" * 64
        suffix = f" \\\n    --hash=sha256:{digest}" if hashed else ""
        (github / "requirements.txt").write_text(
            f"PyYAML==6.0.3{suffix}\nyamllint==1.38.0{suffix}\npathspec==1.1.1{suffix}\n",
            encoding="utf-8",
        )

    def test_accepts_hashed_python_lock(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_python_lock(root)
            check_dependency_locks.validate_python_lock(root)

    def test_rejects_unhashed_python_lock(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_python_lock(root, hashed=False)
            with self.assertRaisesRegex(ValueError, "hash"):
                check_dependency_locks.validate_python_lock(root)

    def test_rejects_python_direct_dependency_drift(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_python_lock(root)
            (root / ".github/requirements.in").write_text("PyYAML==6.0.3\nruff==0.17.8\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "drift"):
                check_dependency_locks.validate_python_lock(root)

    def test_python_package_names_are_compared_case_insensitively(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_python_lock(root)
            lock = root / ".github/requirements.txt"
            lock.write_text(lock.read_text(encoding="utf-8").replace("PyYAML==", "pyyaml=="), encoding="utf-8")
            check_dependency_locks.validate_python_lock(root)

    def write_powershell_manifest(self, root: Path, content: str, *, installer: bool = True):
        folder = root / ".github/powershell"
        folder.mkdir(parents=True)
        (folder / "PSScriptAnalyzer-1.24.0.sha256").write_text(content, encoding="utf-8")
        if installer:
            (folder / "Install-PSScriptAnalyzer.ps1").write_text("$ErrorActionPreference = 'Stop'\n", encoding="utf-8")

    def test_accepts_safe_powershell_manifest(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_powershell_manifest(root, f"{'a' * 64}  PSScriptAnalyzer.psd1\n")
            check_dependency_locks.validate_powershell_manifest(root)

    def test_rejects_unsafe_or_duplicate_powershell_manifest_entries(self):
        digest = "a" * 64
        for content in (f"{digest}  ../escape.ps1\n", f"{digest}  same.ps1\n{digest}  same.ps1\n"):
            with self.subTest(content=content), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                self.write_powershell_manifest(root, content)
                with self.assertRaises(ValueError):
                    check_dependency_locks.validate_powershell_manifest(root)

    def test_rejects_direct_powershell_gallery_install(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            workflows = root / ".github/workflows"
            workflows.mkdir(parents=True)
            (workflows / "ci.yml").write_text(
                "steps:\n  - run: Install-Module PSScriptAnalyzer -RequiredVersion 1.24.0\n",
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ValueError, "PSScriptAnalyzer"):
                check_dependency_locks.validate_workflows(root)

    def test_rejects_unhashed_python_workflow_install(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            workflows = root / ".github/workflows"
            workflows.mkdir(parents=True)
            (workflows / "ci.yml").write_text(
                "steps:\n  - run: python -m pip install -r .github/requirements.txt\n",
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ValueError, "require-hashes"):
                check_dependency_locks.validate_workflows(root)

    def test_requires_powershell_hash_installer(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_powershell_manifest(root, f"{'a' * 64}  PSScriptAnalyzer.psd1\n", installer=False)
            with self.assertRaisesRegex(ValueError, "installer"):
                check_dependency_locks.validate_powershell_manifest(root)


if __name__ == "__main__":
    unittest.main()
