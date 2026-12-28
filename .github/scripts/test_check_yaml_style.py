"""Tests for the repository YAML style and contract gate."""

import tempfile
import textwrap
import unittest
from pathlib import Path

from check_yaml_style import check


def write_yaml(root: Path, relative: str, content: str) -> Path:
    path = root / relative
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(textwrap.dedent(content).lstrip(), encoding="utf-8")
    return path


def write_catalog(root: Path, declarations: str) -> None:
    path = root / "lucidx-tooling/lucidx-config-toolkit/src/main/java/com/lucidx/toolkit/ConfigCatalog.java"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(declarations, encoding="utf-8")


class YamlStyleCheckTest(unittest.TestCase):
    def test_duplicate_explicit_key_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(
                root,
                "config.yaml",
                """
                key: first
                key: second
            """,
            )

            problems = check(root)

        self.assertTrue(any("duplicate key" in problem for problem in problems))

    def test_merge_override_is_allowed(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(
                root,
                "compose.yaml",
                """
                defaults: &defaults
                  cpus: 2
                service:
                  <<: *defaults
                  cpus: 1
            """,
            )

            self.assertEqual([], check(root))

    def test_duplicate_merge_keys_are_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(
                root,
                "compose.yaml",
                """
                first: &first
                  a: 1
                second: &second
                  b: 2
                service:
                  <<: *first
                  <<: *second
            """,
            )

            problems = check(root)

        self.assertTrue(any("duplicate merge key" in problem for problem in problems))

    def test_multi_document_yaml_is_allowed(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(
                root,
                "manifests.yaml",
                """
                apiVersion: v1
                kind: Service
                ---
                apiVersion: v1
                kind: ConfigMap
            """,
            )

            self.assertEqual([], check(root))

    def test_tab_indentation_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(root, "config.yaml", "root:\n\tchild: value\n")

            problems = check(root)

        self.assertTrue(any("tab" in problem.lower() for problem in problems))

    def test_tab_inside_block_scalar_is_allowed(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(root, "config.yaml", "text: |\n  literal\tcontent\n")

            self.assertEqual([], check(root))

    def test_long_line_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(root, "config.yaml", "key: " + "x" * 141 + "\n")

            problems = check(root)

        self.assertTrue(any("line length" in problem for problem in problems))

    def test_service_application_key_order_is_enforced(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(
                root,
                "lucidx-services/demo/src/main/resources/application.yaml",
                """
                spring:
                  application:
                    name: demo
                server:
                  port: 8080
                lucidx:
                  enabled: true
            """,
            )

            problems = check(root)

        self.assertTrue(any("top-level key order" in problem for problem in problems))

    def test_service_application_with_canonical_order_passes(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(
                root,
                "lucidx-services/demo/src/main/resources/application.yaml",
                """
                server:
                  port: 8080
                spring:
                  application:
                    name: demo
                lucidx:
                  enabled: true
                logging:
                  level:
                    root: INFO
            """,
            )

            self.assertEqual([], check(root))

    def test_nacos_environment_variable_missing_from_catalog_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(
                root,
                "lucidx-deploy/nacos/config/application-common.yaml",
                """
                spring:
                  datasource:
                    url: ${MISSING_DB_URL:jdbc:example}
            """,
            )
            write_catalog(
                root,
                """
                final class ConfigCatalog {
                    static final Object VALUE = variable("KNOWN_VAR", "known", "");
                }
            """,
            )

            problems = check(root)

        self.assertTrue(any("missing from ConfigCatalog" in problem for problem in problems))

    def test_commented_catalog_declaration_does_not_count(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(
                root,
                "lucidx-deploy/nacos/config/application-common.yaml",
                """
                spring:
                  datasource:
                    url: ${MISSING_DB_URL:jdbc:example}
            """,
            )
            write_catalog(
                root,
                """
                final class ConfigCatalog {
                    // variable("MISSING_DB_URL", "commented", "");
                    static final Object VALUE = variable("KNOWN_VAR", "known", "");
                }
            """,
            )

            problems = check(root)

        self.assertTrue(any("missing from ConfigCatalog" in problem for problem in problems))

    def test_commented_yaml_placeholder_is_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(
                root,
                "lucidx-deploy/nacos/config/application-common.yaml",
                """
                # ${COMMENTED_VAR:ignored}
                spring:
                  datasource:
                    url: ${KNOWN_VAR:jdbc:example}
            """,
            )
            write_catalog(
                root,
                """
                final class ConfigCatalog {
                    static final Object VALUE = variable("KNOWN_VAR", "known", "");
                }
            """,
            )

            self.assertEqual([], check(root))

    def test_node_modules_is_ignored(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(root, "node_modules/example/config.yaml", "key: [unclosed\n")

            self.assertEqual([], check(root))

    def test_invalid_yaml_does_not_echo_sensitive_source(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(root, "config.yaml", "password: [super-secret-value\n")

            problems = check(root)

        self.assertTrue(any("invalid YAML" in problem for problem in problems))
        self.assertFalse(any("super-secret-value" in problem for problem in problems))

    def test_invalid_yaml_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_yaml(root, "config.yaml", "key: [unclosed\n")

            problems = check(root)

        self.assertTrue(any("invalid YAML" in problem for problem in problems))


if __name__ == "__main__":
    unittest.main()
