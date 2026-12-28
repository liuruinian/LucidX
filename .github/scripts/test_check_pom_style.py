"""Tests for the repository POM style gate."""

import subprocess
import tempfile
import textwrap
import unittest
from pathlib import Path

from check_pom_style import check

HEADER = """\
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>{artifact}</artifactId>
    <version>1.0.0</version>
{body}
</project>
"""


def write_pom(root: Path, relative: str, artifact: str, body: str) -> Path:
    path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(HEADER.format(artifact=artifact, body=textwrap.dedent(body)), encoding="utf-8")
    return path


def bom_import() -> str:
    return """
    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>com.lucidx</groupId>
                <artifactId>lucidx-dependencies</artifactId>
                <version>1.0.0</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>
    """


class PomStyleCheckTest(unittest.TestCase):
    def test_direct_dependency_version_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(
                root,
                "module/pom.xml",
                "module",
                bom_import()
                + """
                <dependencies>
                    <dependency>
                        <groupId>org.example</groupId>
                        <artifactId>direct</artifactId>
                        <version>1.2.3</version>
                    </dependency>
                </dependencies>
            """,
            )

            problems = check(root)

        self.assertTrue(any("direct dependency version" in problem for problem in problems))

    def test_property_dependency_version_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(
                root,
                "module/pom.xml",
                "module",
                bom_import()
                + """
                <dependencies>
                    <dependency>
                        <groupId>org.example</groupId>
                        <artifactId>direct</artifactId>
                        <version>${example.version}</version>
                    </dependency>
                </dependencies>
            """,
            )

            problems = check(root)

        self.assertTrue(any("direct dependency version" in problem for problem in problems))

    def test_test_dependency_before_compile_dependency_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(
                root,
                "module/pom.xml",
                "module",
                bom_import()
                + """
                <dependencies>
                    <dependency>
                        <groupId>org.example</groupId>
                        <artifactId>tests</artifactId>
                        <scope>test</scope>
                    </dependency>
                    <dependency>
                        <groupId>org.example</groupId>
                        <artifactId>runtime</artifactId>
                    </dependency>
                </dependencies>
            """,
            )

            problems = check(root)

        self.assertTrue(any("dependency scope order" in problem for problem in problems))

    def test_compile_dependencies_before_test_dependencies_pass(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(
                root,
                "module/pom.xml",
                "module",
                bom_import()
                + """
                <dependencies>
                    <dependency>
                        <groupId>org.example</groupId>
                        <artifactId>runtime</artifactId>
                    </dependency>
                    <dependency>
                        <groupId>org.example</groupId>
                        <artifactId>tests</artifactId>
                        <scope>test</scope>
                    </dependency>
                </dependencies>
            """,
            )

            self.assertEqual([], check(root))

    def test_stale_description_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(
                root,
                "module/pom.xml",
                "module",
                """
                <description>Legacy S3-4 module on Boot 3.5.16.</description>
            """
                + bom_import(),
            )

            problems = check(root)

        self.assertTrue(any("stale description" in problem for problem in problems))

    def test_module_without_bom_import_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(root, "module/pom.xml", "module", "")

            problems = check(root)

        self.assertTrue(any("lucidx-dependencies BOM import" in problem for problem in problems))

    def test_dependency_management_version_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(
                root,
                "module/pom.xml",
                "module",
                bom_import()
                + """
                <dependencyManagement>
                    <dependencies>
                        <dependency>
                            <groupId>org.example</groupId>
                            <artifactId>managed</artifactId>
                            <version>1.2.3</version>
                        </dependency>
                    </dependencies>
                </dependencyManagement>
            """,
            )

            problems = check(root)

        self.assertTrue(any("dependencyManagement version" in problem for problem in problems))

    def test_profile_dependency_version_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(
                root,
                "module/pom.xml",
                "module",
                bom_import()
                + """
                <profiles>
                    <profile>
                        <id>extra</id>
                        <dependencies>
                            <dependency>
                                <groupId>org.example</groupId>
                                <artifactId>profile-direct</artifactId>
                                <version>1.2.3</version>
                            </dependency>
                        </dependencies>
                    </profile>
                </profiles>
            """,
            )

            problems = check(root)

        self.assertTrue(any("profile extra" in problem for problem in problems))

    def test_node_modules_pom_is_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(root, "node_modules/example/pom.xml", "example", "")

            self.assertEqual([], check(root))

    def test_zero_base_uses_default_branch_merge_base_across_multiple_commits(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_pom(
                root,
                "legacy/pom.xml",
                "legacy",
                """
                <description>Legacy S3-4 module on Boot 3.5.16.</description>
            """
                + bom_import(),
            )
            write_pom(root, "module/pom.xml", "module", bom_import())
            subprocess.run(["git", "init", "-q", "-b", "main"], cwd=root, check=True)
            subprocess.run(["git", "config", "user.email", "test@example.invalid"], cwd=root, check=True)
            subprocess.run(["git", "config", "user.name", "Test"], cwd=root, check=True)
            subprocess.run(["git", "add", "."], cwd=root, check=True)
            subprocess.run(["git", "commit", "-qm", "baseline"], cwd=root, check=True)
            subprocess.run(["git", "switch", "-qc", "feature"], cwd=root, check=True)
            pom = root / "module/pom.xml"
            pom.write_text(
                pom.read_text(encoding="utf-8").replace(
                    "</project>",
                    """
    <dependencies>
        <dependency>
            <groupId>org.example</groupId>
            <artifactId>direct</artifactId>
            <version>1.0.0</version>
        </dependency>
    </dependencies>
</project>
""",
                ),
                encoding="utf-8",
            )
            subprocess.run(["git", "add", "."], cwd=root, check=True)
            subprocess.run(["git", "commit", "-qm", "feature one"], cwd=root, check=True)
            subprocess.run(["git", "commit", "--allow-empty", "-qm", "feature two"], cwd=root, check=True)

            problems = check(root, base="0" * 40)

        self.assertTrue(any("module/pom.xml" in problem for problem in problems))
        self.assertFalse(any("legacy/pom.xml" in problem for problem in problems))

    def test_base_filter_ignores_unchanged_legacy_pom(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            legacy = write_pom(
                root,
                "legacy/pom.xml",
                "legacy",
                """
                <description>Legacy S3-4 module on Boot 3.5.16.</description>
            """
                + bom_import(),
            )
            changed = write_pom(root, "changed/pom.xml", "changed", bom_import())
            subprocess.run(["git", "init", "-q"], cwd=root, check=True)
            subprocess.run(["git", "config", "user.email", "test@example.invalid"], cwd=root, check=True)
            subprocess.run(["git", "config", "user.name", "Test"], cwd=root, check=True)
            subprocess.run(["git", "add", "."], cwd=root, check=True)
            subprocess.run(["git", "commit", "-qm", "baseline"], cwd=root, check=True)
            changed.write_text(
                changed.read_text(encoding="utf-8").replace(
                    "</project>",
                    """
    <dependencies>
        <dependency>
            <groupId>org.example</groupId>
            <artifactId>direct</artifactId>
            <version>1.0.0</version>
        </dependency>
    </dependencies>
</project>
""",
                ),
                encoding="utf-8",
            )

            problems = check(root, base="HEAD")
            self.assertTrue(legacy.is_file())

        self.assertTrue(any("changed/pom.xml" in problem for problem in problems))
        self.assertFalse(any("legacy/pom.xml" in problem for problem in problems))


if __name__ == "__main__":
    unittest.main()
