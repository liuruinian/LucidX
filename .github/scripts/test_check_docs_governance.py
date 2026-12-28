"""Tests for documentation governance checks."""

import tempfile
import unittest
from pathlib import Path

from check_docs_governance import check


def write_markdown(root: Path, relative: str, content: str) -> Path:
    path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")
    return path


class DocsGovernanceCheckTest(unittest.TestCase):
    def test_plan_without_metadata_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(root, "docs/superpowers/plans/example.md", "# Example\n")

            problems = check(root)

        self.assertTrue(any("Status" in problem for problem in problems))
        self.assertTrue(any("Owner" in problem for problem in problems))
        self.assertTrue(any("Created" in problem for problem in problems))
        self.assertTrue(any("Updated" in problem for problem in problems))

    def test_archived_plan_without_active_metadata_passes(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(root, "docs/archive/plans/example.md", "# Archived plan\n")

            self.assertEqual([], check(root))

    def test_plan_with_metadata_passes(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(
                root,
                "docs/superpowers/plans/example.md",
                "# Example\n\n**Status:** Active\n**Owner:** LucidX Maintainers\n"
                "**Created:** 2026-12-28\n**Updated:** 2026-12-28\n**Spec:** [spec](../specs/example.md)\n",
            )
            write_markdown(root, "docs/superpowers/specs/example.md", "# Spec\n")

            self.assertEqual([], check(root))

    def test_active_plan_requires_spec(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(
                root,
                "docs/superpowers/plans/example.md",
                "# Example\n\n**Status:** Active\n**Owner:** LucidX Maintainers\n"
                "**Created:** 2026-12-28\n**Updated:** 2026-12-28\n",
            )

            problems = check(root)

        self.assertTrue(any("Spec" in problem for problem in problems))

    def test_completed_active_plan_must_be_archived(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(
                root,
                "docs/superpowers/plans/example.md",
                "# Example\n\n**Status:** Complete\n**Owner:** LucidX Maintainers\n"
                "**Created:** 2026-12-28\n**Updated:** 2026-12-28\n**Spec:** [spec](spec.md)\n",
            )
            write_markdown(root, "docs/superpowers/plans/spec.md", "# Spec\n")

            problems = check(root)

        self.assertTrue(any("archived" in problem for problem in problems))

    def test_directory_link_is_allowed(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(root, "docs/example.md", "# Example\n\n[directory](implementation/)\n")
            (root / "docs/implementation").mkdir()

            self.assertEqual([], check(root))

    def test_script_readme_without_owner_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(root, ".github/scripts/README.md", "# CI scripts\n")

            problems = check(root)

        self.assertTrue(any("Owner" in problem for problem in problems))

    def test_script_readme_with_owner_passes(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(root, ".github/scripts/README.md", "# CI scripts\n\nOwner: LucidX Maintainers\n")

            self.assertEqual([], check(root))

    def test_broken_local_link_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(root, "docs/example.md", "# Example\n\n[missing](missing.md)\n")

            problems = check(root)

        self.assertTrue(any("missing.md" in problem for problem in problems))

    def test_empty_link_is_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(root, "docs/example.md", "# Example\n\n[empty]()\n")

            self.assertEqual([], check(root))

    def test_external_link_is_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_markdown(root, "docs/example.md", "# Example\n\n[site](https://example.invalid)\n")

            self.assertEqual([], check(root))


if __name__ == "__main__":
    unittest.main()
