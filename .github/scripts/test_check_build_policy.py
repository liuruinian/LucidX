"""构建边界的正向、负向和递归聚合回归测试。"""

import tempfile
import unittest
from pathlib import Path

from check_build_policy import DEFAULT_ROOT, JACKSON2_READERS, check_policy, read_modules


class BuildPolicyTest(unittest.TestCase):
    def setUp(self):
        scratch = DEFAULT_ROOT / "target/a0-policy-tests"
        scratch.mkdir(parents=True, exist_ok=True)
        self.temporary = tempfile.TemporaryDirectory(dir=scratch)
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.modules = [
            ("lucidx-common/core", "core"),
            ("lucidx-starters/web", "web"),
            ("lucidx-starters/orm", "orm"),
            ("lucidx-api/system", "api"),
            ("lucidx-services/system", "system"),
            ("lucidx-services/bff", "bff"),
            ("lucidx-tooling/codegen", "codegen"),
            ("lucidx-extensions/lucidx-workflow", "lucidx-workflow"),
            ("lucidx-extensions/lucidx-report", "lucidx-report"),
            ("lucidx-extensions/lucidx-extension-support", "lucidx-extension-support"),
        ]
        children = "".join(f"<module>{path}</module>" for path, _ in self.modules)
        self.write_pom("", "root", f"<packaging>pom</packaging><modules>{children}</modules>")
        for path, artifact in self.modules:
            self.write_pom(path, artifact)

    def write_pom(self, path, artifact, extra=""):
        directory = self.root / path
        directory.mkdir(parents=True, exist_ok=True)
        (directory / "pom.xml").write_text(
            '<project xmlns="http://maven.apache.org/POM/4.0.0">'
            f"<modelVersion>4.0.0</modelVersion><groupId>com.lucidx</groupId>"
            f"<artifactId>{artifact}</artifactId>{extra}</project>",
            encoding="utf-8",
        )

    def dependency(self, path, group, artifact):
        name = dict(self.modules)[path]
        self.write_pom(
            path,
            name,
            f"<dependencies><dependency><groupId>{group}</groupId>"
            f"<artifactId>{artifact}</artifactId></dependency></dependencies>",
        )

    def test_valid_modules_pass(self):
        self.dependency("lucidx-services/system", "com.lucidx", "api")
        self.assertEqual([], check_policy(self.root))

    def test_common_cannot_depend_on_starter(self):
        self.dependency("lucidx-common/core", "com.lucidx", "web")
        self.assertIn("R1", check_policy(self.root)[0])

    def test_starters_cannot_depend_on_each_other(self):
        self.dependency("lucidx-starters/web", "com.lucidx", "orm")
        self.assertIn("R2", check_policy(self.root)[0])

    def test_starter_rejects_non_optional_external_capabilities(self):
        for extra in ("", "<optional>false</optional>", "<scope>runtime</scope>"):
            with self.subTest(declaration=extra):
                self.write_pom(
                    "lucidx-starters/web",
                    "lucidx-web-spring-boot-starter",
                    "<dependencies><dependency><groupId>org.springframework.data</groupId>"
                    f"<artifactId>spring-data-redis</artifactId>{extra}</dependency></dependencies>",
                )
                self.assertTrue(any("R3" in error for error in check_policy(self.root)))

    def test_starter_allows_owned_optional_and_non_exported_dependencies(self):
        for extra in ("<optional>true</optional>", "<scope>test</scope>", "<scope>provided</scope>"):
            with self.subTest(declaration=extra):
                self.write_pom(
                    "lucidx-starters/web",
                    "lucidx-web-spring-boot-starter",
                    "<dependencies><dependency><groupId>org.springframework.boot</groupId>"
                    "<artifactId>spring-boot-starter-webmvc</artifactId></dependency>"
                    "<dependency><groupId>org.example</groupId>"
                    f"<artifactId>new-client</artifactId>{extra}</dependency></dependencies>",
                )
                self.assertEqual([], check_policy(self.root))

    def test_only_legacy_storage_adapters_may_export_jackson_two(self):
        self.dependency("lucidx-starters/web", "com.fasterxml.jackson.core", "jackson-databind")
        self.assertTrue(any("R3" in error for error in check_policy(self.root)))

    def test_legacy_jackson_reader_allowlist_is_explicit_and_bounded(self):
        self.assertEqual(
            {
                "lucidx-services/lucidx-auth/src/main/java/com/lucidx/auth/redis/AuthorizationCodec.java",
                "lucidx-starters/lucidx-audit-spring-boot-starter/src/main/java/com/lucidx/common/audit/AuditJson.java",
                "lucidx-starters/lucidx-redis-spring-boot-starter/src/main/java/com/lucidx/common/redis/"
                "autoconfigure/LxRedisAutoConfiguration.java",
                "lucidx-tooling/lucidx-codegen/src/main/java/com/lucidx/codegen/Manifest.java",
            },
            set(JACKSON2_READERS),
        )

    def test_starter_profiles_and_unrecognized_capabilities_are_also_checked(self):
        self.write_pom(
            "lucidx-starters/web",
            "lucidx-web-spring-boot-starter",
            "<profiles><profile><id>prod</id><dependencies><dependency>"
            "<groupId>org.example</groupId><artifactId>new-client</artifactId>"
            "</dependency></dependencies></profile></profiles>",
        )
        self.assertTrue(any("R3" in error for error in check_policy(self.root)))

    def test_core_cannot_link_extensions_even_in_an_optional_profile(self):
        for source in ("lucidx-services/system", "lucidx-common/core", "lucidx-api/system", "lucidx-starters/orm"):
            with self.subTest(source=source):
                self.write_pom(
                    source,
                    dict(self.modules)[source],
                    """
                    <profiles><profile><id>extra</id><dependencies><dependency>
                        <groupId>com.lucidx</groupId>
                        <artifactId>lucidx-workflow</artifactId>
                        <optional>true</optional>
                    </dependency></dependencies></profile></profiles>
                """,
                )
                self.assertTrue(any(source in error and "R7" in error for error in check_policy(self.root)))

    def test_extensions_link_only_contracts_and_shared_implementation_support(self):
        source = "lucidx-extensions/lucidx-workflow"
        for dependency in ("api", "web", "core", "lucidx-extension-support"):
            with self.subTest(dependency=dependency):
                self.dependency(source, "com.lucidx", dependency)
                self.assertEqual([], check_policy(self.root))

        for dependency in ("system", "lucidx-report"):
            with self.subTest(dependency=dependency):
                self.dependency(source, "com.lucidx", dependency)
                self.assertTrue(any("R7" in error for error in check_policy(self.root)))

    def test_service_cannot_depend_on_bff(self):
        self.dependency("lucidx-services/system", "com.lucidx", "bff")
        self.assertIn("R4", check_policy(self.root)[0])

    def test_api_cannot_depend_on_service_or_starter(self):
        for target in ["bff", "web"]:
            with self.subTest(target=target):
                self.dependency("lucidx-api/system", "com.lucidx", target)
                self.assertIn("R4", check_policy(self.root)[0])

    def test_common_cannot_depend_on_framework(self):
        self.dependency("lucidx-common/core", "org.springframework", "spring-web")
        self.assertIn("R6", check_policy(self.root)[0])

    def test_boot_application_cannot_be_in_tooling(self):
        file = self.root / "lucidx-tooling/codegen/src/main/java/Bad.java"
        file.parent.mkdir(parents=True)
        file.write_text("@SpringBootApplication class Bad {}", encoding="utf-8")
        self.assertIn("R5", check_policy(self.root)[0])

    def test_comments_and_strings_do_not_trigger_startup_rule(self):
        file = self.root / "lucidx-tooling/codegen/src/main/java/Good.java"
        file.parent.mkdir(parents=True)
        file.write_text(
            '/* @SpringBootApplication */ class Good { String text = "@SpringBootApplication"; }', encoding="utf-8"
        )
        self.assertEqual([], check_policy(self.root))

    def test_java_source_guard_covers_service_modules_and_ignores_comments_and_literals(self):
        source = self.root / "lucidx-services/system/src/main/java/Example.java"
        source.parent.mkdir(parents=True)
        source.write_text(
            "import com.fasterxml.jackson.annotation.JsonIgnore; "
            'class Example { String text = "var x = 1"; /* com.fasterxml.jackson.databind */ }',
            encoding="utf-8",
        )
        self.assertEqual([], check_policy(self.root))
        source.write_text(
            "import com.fasterxml.jackson.databind.ObjectMapper; class Example { void run() { var value = 42; } }",
            encoding="utf-8",
        )
        findings = check_policy(self.root)
        self.assertTrue(any("Jackson 3" in problem for problem in findings))
        self.assertTrue(any("var" in problem for problem in findings))

    def test_nested_aggregator_is_discovered(self):
        self.write_pom(
            "lucidx-tooling/codegen", "codegen", "<packaging>pom</packaging><modules><module>core</module></modules>"
        )
        self.write_pom("lucidx-tooling/codegen/core", "codegen-core")
        self.assertIn("codegen-core", [module.artifact for module in read_modules(self.root)])

    def test_module_cannot_escape_workspace(self):
        self.write_pom("", "root", "<modules><module>../outside</module></modules>")
        with self.assertRaisesRegex(ValueError, "越界"):
            read_modules(self.root)


if __name__ == "__main__":
    unittest.main()
