"""Tests for Java comment hygiene checks."""

import tempfile
import unittest
from pathlib import Path

from check_java_comments import check


def write_java(root: Path, relative: str, content: str) -> Path:
    path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")
    return path


class JavaCommentCheckTest(unittest.TestCase):
    def test_historical_phase_marker_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "/**\n * Legacy S3-5 phase.\n */\nclass Example {}\n")

            problems = check(root)

        self.assertTrue(any("historical" in problem for problem in problems))
        self.assertTrue(any("Example.java:2" in problem for problem in problems))

    def test_ai_marker_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "// AI-generated helper\nclass Example {}\n")

            problems = check(root)

        self.assertTrue(any("AI" in problem for problem in problems))

    def test_todo_without_ticket_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "// TODO: cleanup\nclass Example {}\n")

            problems = check(root)

        self.assertTrue(any("TODO/FIXME" in problem for problem in problems))

    def test_todo_with_ticket_is_allowed(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(
                root,
                "Example.java",
                "// TODO(LUCIDX-123): cleanup\n// FIXME #456: align message\nclass Example {}\n",
            )

            self.assertEqual([], check(root))

    def test_marker_inside_string_literal_is_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", 'class Example { String value = "S3-5 TODO AI-generated"; }\n')

            self.assertEqual([], check(root))

    def test_marker_inside_text_block_is_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", 'class Example { String value = """\nS3-5 TODO AI-generated\n"""; }\n')

            self.assertEqual([], check(root))

    def test_multiline_comment_reports_marker_line(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "/* first\n * second\n * FIXME: later\n */\nclass Example {}\n")

            problems = check(root)

        self.assertTrue(any("Example.java:3" in problem for problem in problems))

    def test_text_block_escaped_backslash_does_not_hide_following_comment(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(
                root,
                "Example.java",
                'class Example { String value = """\n\\\\"""\n; }\n// TODO outside\n',
            )

            problems = check(root)

        self.assertTrue(any("TODO/FIXME" in problem for problem in problems))

    def test_unicode_escape_delimiters_are_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "class Example { String value = \\u0022// TODO\\u0022; }\n")

            problems = check(root)

        self.assertTrue(any("Unicode escape" in problem for problem in problems))

    def test_unicode_escaped_comment_delimiter_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "\\u002f\\u002f TODO\nclass Example {}\n")

            problems = check(root)

        self.assertTrue(any("Unicode escape" in problem for problem in problems))

    def test_markers_adjacent_to_cjk_are_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "// TODO清理\n// FIXME问题\n// S3-5阶段\nclass Example {}\n")

            problems = check(root)

        self.assertTrue(any("TODO/FIXME" in problem for problem in problems))
        self.assertTrue(any("historical" in problem for problem in problems))

    def test_each_todo_requires_its_own_ticket(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "// TODO: cleanup; FIXME #123: tracked\nclass Example {}\n")

            problems = check(root)

        self.assertTrue(any("TODO/FIXME" in problem for problem in problems))

    def test_ticket_prefix_is_not_accepted(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "// TODO: LUCIDX-123abc\nclass Example {}\n")

            problems = check(root)

        self.assertTrue(any("TODO/FIXME" in problem for problem in problems))

    def test_ai_authorship_patterns_are_enforced_precisely(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(
                root,
                "Example.java",
                "// Generated by AI\n// GitHub Copilot integration is configured\n"
                "// 阶段 1：租户生命周期\n// Spring Boot 3 compatibility\nclass Example {}\n",
            )

            problems = check(root)

        self.assertTrue(any("AI" in problem for problem in problems))
        self.assertTrue(any("historical" in problem for problem in problems))
        self.assertFalse(any("Copilot integration" in problem for problem in problems))
        self.assertFalse(any("阶段 1" in problem for problem in problems))

    def test_unicode_line_separator_does_not_increment_line(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_java(root, "Example.java", "/* first\u2028TODO */\nclass Example {}\n")

            problems = check(root)

        self.assertTrue(any("Example.java:1" in problem for problem in problems))

    def test_missing_root_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "missing"

            with self.assertRaisesRegex(ValueError, "root"):
                check(root)


if __name__ == "__main__":
    unittest.main()
