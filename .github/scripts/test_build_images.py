"""Tests for the Python image build entry point."""

import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from types import ModuleType
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "lucidx-deploy/scripts"))

import build_images


class BuildImagesTest(unittest.TestCase):
    def test_project_version_reads_root_version(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "pom.xml").write_text(
                "<project><version>1.2.3</version></project>",
                encoding="utf-8",
            )

            self.assertEqual("1.2.3", build_images.project_version(root))

    def test_project_version_reads_parent_version(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "pom.xml").write_text(
                "<project><parent><version>1.2.3-SNAPSHOT</version></parent></project>",
                encoding="utf-8",
            )

            self.assertEqual("1.2.3-SNAPSHOT", build_images.project_version(root))

    def test_resolve_revision_checks_git_status_failure(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            with patch.object(
                build_images.subprocess,
                "run",
                side_effect=[
                    type("Result", (), {"stdout": "abc123"})(),
                    subprocess.CalledProcessError(1, ["git", "status"]),
                ],
            ):
                with self.assertRaises(subprocess.CalledProcessError):
                    build_images.resolve_revision(root, None)

    def test_plan_prints_expected_targets(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            output = []

            with patch("builtins.print", side_effect=lambda value: output.append(value)):
                build_images.print_plan("1.2.3", "rc-2", "example", root)

        self.assertEqual(5, len(output))
        self.assertEqual(
            "lucidx-services/lucidx-auth/target/lucidx-auth-1.2.3.jar -> example/lucidx-auth:rc-2",
            output[0],
        )
        self.assertEqual("lucidx-fe/dist -> example/frontend:rc-2", output[-1])

    def test_build_uses_project_version_for_jars_and_explicit_tag_for_images(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for service in build_images.SERVICES:
                jar = root / "lucidx-services" / service / "target" / f"{service}-1.2.3.jar"
                jar.parent.mkdir(parents=True)
                jar.touch()
            quickstart = ModuleType("quickstart")
            quickstart.build = Mock()
            with (
                patch.object(build_images, "ROOT", root),
                patch.object(build_images, "maven_executable", return_value=["mvn"]),
                patch.object(build_images.subprocess, "run") as run,
                patch.object(build_images, "resolve_revision", return_value="abc123"),
                patch.dict(sys.modules, {"quickstart": quickstart}),
            ):
                build_images.build("1.2.3", "rc-2", "example", None, None)

        self.assertEqual(["mvn", "-B", "-ntp", "clean", "package"], run.call_args_list[2].args[0])
        quickstart.build.assert_called_once_with("rc-2", "abc123", "example")


if __name__ == "__main__":
    unittest.main()
