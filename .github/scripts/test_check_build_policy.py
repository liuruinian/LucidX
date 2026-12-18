"""构建边界的正向、负向和递归聚合回归测试。"""

from pathlib import Path
import tempfile
import unittest

from check_build_policy import DEFAULT_ROOT, check_policy, read_modules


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
            f"<artifactId>{artifact}</artifactId>{extra}</project>", encoding="utf-8",
        )

    def dependency(self, path, group, artifact):
        name = dict(self.modules)[path]
        self.write_pom(path, name, f"<dependencies><dependency><groupId>{group}</groupId>"
                       f"<artifactId>{artifact}</artifactId></dependency></dependencies>")

    def test_valid_modules_pass(self):
        self.dependency("lucidx-services/system", "com.lucidx", "api")
        self.assertEqual([], check_policy(self.root))

    def test_common_cannot_depend_on_starter(self):
        self.dependency("lucidx-common/core", "com.lucidx", "web")
        self.assertIn("R1", check_policy(self.root)[0])

    def test_starters_cannot_depend_on_each_other(self):
        self.dependency("lucidx-starters/web", "com.lucidx", "orm")
        self.assertIn("R2", check_policy(self.root)[0])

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
        file.write_text('/* @SpringBootApplication */ class Good { String text = "@SpringBootApplication"; }',
                        encoding="utf-8")
        self.assertEqual([], check_policy(self.root))

    def test_nested_aggregator_is_discovered(self):
        self.write_pom("lucidx-tooling/codegen", "codegen", "<packaging>pom</packaging><modules><module>core</module></modules>")
        self.write_pom("lucidx-tooling/codegen/core", "codegen-core")
        self.assertIn("codegen-core", [module.artifact for module in read_modules(self.root)])

    def test_module_cannot_escape_workspace(self):
        self.write_pom("", "root", "<modules><module>../outside</module></modules>")
        with self.assertRaisesRegex(ValueError, "越界"):
            read_modules(self.root)


if __name__ == "__main__":
    unittest.main()
