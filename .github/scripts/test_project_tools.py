"""工程入口必须可独立复现，不能从开发机镜像地址或隐式版本获取构建工具。"""

import os
import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]


class ProjectToolsTest(unittest.TestCase):
    def test_build_gates_use_the_same_project_wrapper(self):
        from project_maven import maven_command

        command = maven_command()
        expected = [str(ROOT / "mvnw.cmd")] if os.name == "nt" else ["sh", str(ROOT / "mvnw")]
        self.assertEqual(expected, command)
        for name in ("check_build_policy.py", "check_generated_artifacts.py"):
            source = (ROOT / ".github/scripts" / name).read_text("utf-8")
            self.assertIn("maven_command()", source)
            self.assertNotIn('which("mvn', source)
        ci = (ROOT / ".github/workflows/ci.yml").read_text("utf-8")
        self.assertNotRegex(ci, re.compile(r"(?m)(?:^|\s)mvn\s+-"))
        self.assertIn("sh ./mvnw -B", ci)

    def test_quality_gate_runs_both_static_analysis_and_adopted_style(self):
        tools = ROOT / ".github/quality"
        pom = ET.parse(tools / "pom.xml")
        plugins = {node.findtext("{*}artifactId"): node for node in pom.findall("./{*}build/{*}plugins/{*}plugin")}
        for name in ("maven-checkstyle-plugin", "maven-pmd-plugin"):
            plugin = plugins[name]
            self.assertRegex(plugin.findtext("{*}version"), r"^\d+\.\d+\.\d+$")
            self.assertEqual(plugin.findtext("{*}configuration/{*}failOnViolation"), "true")
            self.assertEqual(plugin.findtext("{*}executions/{*}execution/{*}goals/{*}goal"), "check")
            self.assertEqual(plugin.findtext("{*}executions/{*}execution/{*}phase"), "validate")
        sources = {"lucidx-*/**/src/main/java/**/*.java", "lucidx-*/**/src/test/java/**/*.java"}
        includes = "{*}configuration/{*}includes"
        self.assertEqual(sources, set(plugins["maven-checkstyle-plugin"].findtext(includes).split(",")))
        self.assertEqual(sources, {item.text for item in plugins["maven-pmd-plugin"].findall(includes + "/{*}include")})
        checks = {node.get("name") for node in ET.parse(tools / "checkstyle.xml").iter("module")}
        self.assertLessEqual(
            {
                "AvoidStarImport",
                "UnusedImports",
                "ImportOrder",
                "LineLength",
                "NeedBraces",
                "RightCurly",
                "RequireThis",
                "NewlineAtEndOfFile",
                "MatchXpath",
                "IllegalImport",
                "LocalVariableName",
                "ParameterName",
                "LambdaParameterName",
                "CatchParameterName",
            },
            checks,
        )
        pmd = {node.get("ref") for node in ET.parse(tools / "pmd.xml").findall("{*}rule")}
        self.assertIn("category/java/errorprone.xml/BrokenNullCheck", pmd)
        self.assertIn("category/java/security.xml", pmd)
        self.assertIn("category/java/bestpractices.xml/MissingOverride", pmd)
        workflow = (ROOT / ".github/workflows/ci.yml").read_text("utf-8")
        self.assertIn("-f .github/quality/pom.xml validate", workflow)

    def test_web_modules_use_modular_boot_starters_and_binding_validation(self):
        for path in ROOT.glob("lucidx-*/lucidx-*/pom.xml"):
            dependencies = ET.parse(path).findall("./{*}dependencies/{*}dependency")
            names = {
                node.findtext("{*}artifactId")
                for node in dependencies
                if node.findtext("{*}groupId") == "org.springframework.boot"
            }
            with self.subTest(module=path.parent.name):
                self.assertNotIn("spring-boot-starter-web", names)
                if "spring-boot-starter-webmvc" in names:
                    self.assertIn("spring-boot-starter-webmvc-test", names)
                if path.parent.name in ("lucidx-gateway", "lucidx-bff"):
                    self.assertIn("spring-boot-starter-validation", names)
                    self.assertIn("spring-boot-starter-webflux-test", names)

    def test_mybatis_version_excludes_vulnerable_ognl(self):
        document = ET.parse(ROOT / "lucidx-dependencies/pom.xml").getroot()
        self.assertEqual("3.5.20", document.findtext("{*}properties/{*}mybatis.version"))
        managed = {
            (node.findtext("{*}groupId"), node.findtext("{*}artifactId")): node.findtext("{*}version")
            for node in document.findall("{*}dependencyManagement/{*}dependencies/{*}dependency")
        }
        self.assertEqual("${mybatis.version}", managed.get(("org.mybatis", "mybatis")))

    def test_developer_tools_are_pinned_and_wired(self):
        requirements = (ROOT / ".github/requirements.txt").read_text("utf-8")
        self.assertIn("ruff==0.17.8", requirements)
        self.assertIn("yamllint==1.38.0", requirements)
        self.assertTrue((ROOT / "pyproject.toml").is_file())
        self.assertTrue((ROOT / ".markdownlint.jsonc").is_file())

        workflow = (ROOT / ".github/workflows/ci.yml").read_text("utf-8")
        for command in (
            "ruff check",
            "ruff format --check",
            "python -m yamllint -c .yamllint.yml --format parsable .",
            "PSScriptAnalyzer",
            "markdownlint-cli2@0.25.0",
            "check_docs_governance.py",
            "check_java_comments.py",
            "check_script_inventory.py",
            "check_dependency_locks.py",
            "Install-PSScriptAnalyzer.ps1",
            "resolve_change_base.py",
        ):
            self.assertIn(command, workflow)

    def test_change_scoped_checks_use_full_history_and_fail_closed(self):
        workflow_path = ROOT / ".github/workflows/ci.yml"
        workflow = yaml.safe_load(workflow_path.read_text("utf-8"))
        steps = workflow["jobs"]["backend_unit"]["steps"]
        checkout = next(step for step in steps if step.get("uses", "").startswith("actions/checkout"))
        self.assertEqual(0, checkout["with"]["fetch-depth"])
        self.assertTrue(any("python .github/scripts/check_java_comments.py" in step.get("run", "") for step in steps))
        self.assertTrue(
            any("python .github/scripts/check_script_inventory.py" in step.get("run", "") for step in steps)
        )
        dict_steps = [
            step for step in steps if "python .github/scripts/test_dict_readability.py" in step.get("run", "")
        ]
        self.assertTrue(dict_steps)
        self.assertTrue(all("if" not in step and not step.get("continue-on-error") for step in dict_steps))

        codegen_steps = workflow["jobs"]["codegen_drift"]["steps"]
        self.assertTrue(
            any(
                "python -m pip install --require-hashes -r .github/requirements.txt" in step.get("run", "")
                for step in codegen_steps
            )
        )

        source = workflow_path.read_text("utf-8")
        ruff_steps = [step for step in steps if "python -m ruff check ." in step.get("run", "")]
        self.assertTrue(ruff_steps)
        self.assertTrue(any("python -m ruff format --check ." in step.get("run", "") for step in ruff_steps))
        self.assertTrue(all("if" not in step and not step.get("continue-on-error") for step in ruff_steps))
        self.assertIn('> "$RUNNER_TEMP/markdown-files"', source)

    def test_wrapper_has_pinned_distribution_and_checksum(self):
        path = ROOT / ".mvn/wrapper/maven-wrapper.properties"
        self.assertTrue(path.is_file())
        entries = dict(
            line.strip().split("=", 1)
            for line in path.read_text("utf-8").splitlines()
            if line.strip() and not line.lstrip().startswith("#")
        )
        self.assertEqual("only-script", entries["distributionType"])
        self.assertEqual("3.3.4", entries["wrapperVersion"])
        self.assertEqual(
            "https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.16/apache-maven-3.9.16-bin.zip",
            entries["distributionUrl"],
        )
        self.assertEqual(
            "5af3b743dd8b876b5c45da33b676251e5f1687712644abb4ee519ca56e1d89ce", entries["distributionSha256Sum"]
        )
        for name in ("mvnw", "mvnw.cmd"):
            script = (ROOT / name).read_bytes()
            self.assertNotIn(b"\r", script)
            self.assertIn(b"distributionSha256Sum", script)
            self.assertIn(b"Apache Software Foundation", script)


if __name__ == "__main__":
    unittest.main()
