"""Check the offline add-on assembly without Maven, a registry or a running host."""

import re
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

import yaml

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "lucidx-deploy/scripts"))

# Imports follow sys.path setup so the scripts can run from a clean checkout.
import prepare_extensions as bundle  # noqa: E402
import run_local_stack as local  # noqa: E402


class AssemblyTests(unittest.TestCase):
    def test_flowable_tables_are_reviewed_individually_for_the_pinned_schema(self):
        directory = ROOT / "lucidx-deploy/sql/migration/workflow"
        sql = (directory / "V110000_1__flowable_8_postgresql.sql").read_text(encoding="utf-8")
        review = (ROOT / "docs/ops/EXTENSIONS.md").read_text(encoding="utf-8")

        tables = re.findall(r"create table (\w+)", sql, re.IGNORECASE)
        reviewed = re.findall(r"\b(?:ACT|FLW)_\w+?\b", review, re.ASCII)

        self.assertEqual(32, len(tables))
        self.assertCountEqual(tables, reviewed)

    def test_ci_verifies_the_same_extension_jars_as_the_core_smoke(self):
        workflow = yaml.safe_load((ROOT / ".github/workflows/ci.yml").read_text(encoding="utf-8"))
        jobs = workflow["jobs"]
        builds = jobs["backend_integration"]["steps"]
        smoke = jobs["stack_smoke"]["steps"]
        bundles = [step["with"] for step in builds if step.get("with", {}).get("name") == "stack-extensions"]

        self.assertEqual(1, len(bundles))
        self.assertIn("lucidx-extensions/*/target/extension-lib/*.jar", bundles[0]["path"])
        self.assertIn({"name": "stack-extensions", "path": "lucidx-extensions"}, [step.get("with") for step in smoke])
        commands = [step.get("run") for step in smoke]
        for probe in ("verify_extensions.py matrix", "verify_extensions.py e2e", "verify_extension_edge.py"):
            self.assertIn(f"python -u lucidx-deploy/scripts/{probe}", commands)

    def test_properties_launcher_is_opt_in_and_exclusive_to_system(self):
        system = Path("system.jar")
        core = local.launch_args("system", system, None)
        self.assertEqual(core, ["-jar", str(system)])

        enabled = local.launch_args("system", system, self.out)
        self.assertEqual(
            enabled,
            [
                "-Dloader.path=" + str(self.out),
                "-cp",
                str(system),
                "org.springframework.boot.loader.launch.PropertiesLauncher",
            ],
        )
        with self.assertRaises(ValueError):
            local.launch_args("auth", system, self.out)

        with self.assertRaises(ValueError):
            local.launch_args("system", system, self.root / "unexpected,classpath")

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.out = self.root / "release"

        for name in ("extension-support", "rule", "report"):
            self.jar(name, "lucidx-" + name + "-1.0.jar")
            self.jar(name, "lucidx-" + name + "-1.0-tests.jar")

        for library in ("pdfbox", "pdfbox-io", "fontbox"):
            self.jar("report", "extension-lib/" + library + "-3.0.8.jar")

    def jar(self, name, filename):
        path = self.root / ("lucidx-" + name) / "target" / filename
        path.parent.mkdir(parents=True, exist_ok=True)
        with ZipFile(path, "w") as jar:
            jar.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n")
        return path

    def test_only_selected_features_and_single_support_jar(self):
        bundle.prepare(self.root, self.out, ["rule"])

        self.assertEqual(
            sorted(path.name for path in self.out.iterdir()),
            [
                "lucidx-extension-support-1.0.jar",
                "lucidx-rule-1.0.jar",
            ],
        )
        with self.assertRaises(FileExistsError):
            bundle.prepare(self.root, self.out, ["report"])

    def test_report_includes_pdf_dependencies_and_no_host_libraries(self):
        bundle.prepare(self.root, self.out, ["report", "rule"])

        self.assertEqual(len(list(self.out.iterdir())), 6)
        self.assertTrue((self.out / "pdfbox-io-3.0.8.jar").is_file())

    def test_host_override_stale_or_missing_build_fails_without_creating_output(self):
        unexpected = self.jar("report", "extension-lib/spring-core-8.0.jar")
        with self.assertRaisesRegex(ValueError, "spring-core"):
            bundle.prepare(self.root, self.out, ["report"])

        unexpected.unlink()
        self.jar("report", "extension-lib/fontbox-1.0.jar")
        for features in (["report"], ["workflow"], ["../system"], [], ["rule", "rule"]):
            with self.subTest(features=features), self.assertRaises(ValueError):
                bundle.prepare(self.root, self.out, features)

        self.assertFalse(self.out.exists())

    def test_bad_or_missing_dependency_rejected(self):
        pdfbox = self.root / "lucidx-report/target/extension-lib/pdfbox-3.0.8.jar"
        pdfbox.write_bytes(b"truncated")
        with self.assertRaises(ValueError):
            bundle.prepare(self.root, self.out, ["report"])

        pdfbox.unlink()
        with self.assertRaises(ValueError):
            bundle.prepare(self.root, self.out, ["report"])

        self.assertFalse(self.out.exists())

    def test_actual_build_declares_runtime_libraries_at_package(self):
        for name in ("report", "workflow"):
            pom = ROOT / "lucidx-extensions" / ("lucidx-" + name) / "pom.xml"
            xml = pom.read_text(encoding="utf-8")
            self.assertIn("<goal>copy-dependencies</goal>", xml)
            self.assertIn("<includeScope>runtime</includeScope>", xml)
            self.assertIn("<includeGroupIds>", xml)
            self.assertIn("${project.build.directory}/extension-lib", xml)
