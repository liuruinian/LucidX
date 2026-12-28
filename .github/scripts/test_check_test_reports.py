"""测试报告和覆盖率门禁的失败场景回归。"""

import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from check_build_policy import DEFAULT_ROOT
from check_test_reports import (
    build_path,
    check_changed_coverage,
    check_reports,
    parse_junit,
    parse_patch,
    read_coverage,
)


class TestReportGateTest(unittest.TestCase):
    def setUp(self):
        scratch = DEFAULT_ROOT / "target/a0-report-tests"
        scratch.mkdir(parents=True, exist_ok=True)
        self.temporary = tempfile.TemporaryDirectory(dir=scratch)
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.module = "lucidx-common/core"
        self.reports = self.root / self.module / "target/surefire-reports"
        self.reports.mkdir(parents=True)
        self.config = {
            "requiredUnitSuites": ["CoreTest"],
            "requiredIntegrationSuites": ["PgTest"],
            "lineCoverage": {"common": 0.7, "domain": 0.7, "changed": 0.6},
        }
        namespace = 'xmlns="http://maven.apache.org/POM/4.0.0"'
        (self.root / "pom.xml").write_text(
            f"<project {namespace}><artifactId>root</artifactId><packaging>pom</packaging>"
            f"<modules><module>{self.module}</module></modules></project>",
            encoding="utf-8",
        )
        (self.root / self.module / "pom.xml").write_text(
            f"<project {namespace}><artifactId>core</artifactId></project>",
            encoding="utf-8",
        )

    def report(self, name="CoreTest", child="", tests=1, skipped=0):
        path = self.reports / f"TEST-{name}.xml"
        path.write_text(
            f'<testsuite name="{name}" tests="{tests}" skipped="{skipped}" failures="0" errors="0">'
            f'<testcase classname="{name}" name="test">{child}</testcase></testsuite>',
            encoding="utf-8",
        )
        return path

    def coverage(self, covered=7, missed=3):
        path = self.root / self.module / "target/site/jacoco/jacoco.xml"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(
            '<report><package name="demo"><sourcefile name="Core.java">'
            '<line nr="1" ci="1" mi="0"/><line nr="2" ci="0" mi="1"/>'
            "</sourcefile></package>"
            f'<counter type="LINE" covered="{covered}" missed="{missed}"/></report>',
            encoding="utf-8",
        )

    def test_evidence_contains_only_relative_references_counts_and_digests(self):
        import check_test_reports as gate

        self.report(child="<system-out>private test output</system-out>")
        self.report("PgTest")
        self.coverage()
        destination = self.root / "integration.json"
        reports = check_reports(self.root, "integration", self.config)
        gate.write_evidence(destination, self.root, "integration", "target", reports)
        raw = destination.read_text(encoding="utf-8")
        self.assertNotIn("private test output", raw)
        self.assertNotIn(self.root.name, raw)
        summary = json.loads(raw)
        self.assertEqual(summary["mode"], "integration")
        self.assertIs(summary["passed"], True)
        self.assertEqual(summary["totals"]["tests"], 2)
        self.assertEqual(summary["modules"][0]["coverage"]["counters"][0]["covered"], "7")
        self.assertEqual(len(summary["suites"]), 2)
        self.assertRegex(summary["suites"][0]["sha256"], r"^[0-9a-f]{64}$")
        with self.assertRaises(FileExistsError):
            gate.write_evidence(destination, self.root, "integration", "target", reports)
        self.report("PgTest", child="<failure/>")
        with self.assertRaises(ValueError):
            gate.write_evidence(self.root / "changed.json", self.root, "integration", "target", reports)

    def test_partial_failed_run_exports_counts_without_console_or_failure_details_and_exits_nonzero(self):
        import check_test_reports as gate

        (self.root / ".github").mkdir()
        (self.root / ".github/test-gates.json").write_text(json.dumps(self.config), encoding="utf-8")
        self.report(child="<failure>private exception detail</failure><system-err>private log</system-err>")
        destination = self.root / "failed.json"
        argv = [
            "check_test_reports.py",
            "--mode",
            "integration",
            "--root",
            str(self.root),
            "--evidence",
            str(destination),
        ]
        with patch.object(sys, "argv", argv):
            self.assertEqual(gate.main(), 1)
        raw = destination.read_text(encoding="utf-8")
        self.assertNotIn("private", raw)
        summary = json.loads(raw)
        self.assertIs(summary["passed"], False)
        self.assertEqual(summary["totals"]["failures"], 1)

    def test_isolated_build_directory_is_used_for_reports_and_coverage(self):
        report = self.report()
        self.coverage()
        isolated = self.root / self.module / "target/a1-verify"
        (isolated / "surefire-reports").mkdir(parents=True)
        report.rename(isolated / "surefire-reports" / report.name)
        coverage = self.root / self.module / "target/site/jacoco/jacoco.xml"
        (isolated / "site/jacoco").mkdir(parents=True)
        coverage.rename(isolated / "site/jacoco/jacoco.xml")
        self.assertTrue(check_reports(self.root, "unit", self.config, "target/a1-verify"))
        self.assertTrue(read_coverage(self.root, self.config, "target/a1-verify"))
        with self.assertRaisesRegex(ValueError, "没有测试报告"):
            check_reports(self.root, "unit", self.config)

    def test_build_directory_cannot_escape_module(self):
        for directory in ["../outside", str(self.root), ""]:
            with self.subTest(directory=directory), self.assertRaises(ValueError):
                build_path(self.root, Path(self.module), directory)

    def test_missing_reports_fail(self):
        with self.assertRaisesRegex(ValueError, "没有测试报告"):
            check_reports(self.root, "unit", self.config)

    def test_empty_suite_fails(self):
        self.report(tests=0)
        with self.assertRaisesRegex(ValueError, "数量不一致"):
            check_reports(self.root, "unit", self.config)

    def test_all_skipped_module_fails(self):
        self.report(child="<skipped/>", skipped=1)
        with self.assertRaisesRegex(ValueError, "没有实际执行"):
            check_reports(self.root, "unit", self.config)

    def test_unit_build_does_not_require_pg_suite(self):
        self.report()
        self.assertEqual(1, len(check_reports(self.root, "unit", self.config)))

    def test_missing_pg_suite_fails_integration(self):
        self.report()
        with self.assertRaisesRegex(ValueError, "必需测试未执行"):
            check_reports(self.root, "integration", self.config)

    def test_skipped_case_is_detected_even_when_attribute_is_zero(self):
        self.report()
        self.report("PgTest", child="<skipped/>")
        with self.assertRaisesRegex(ValueError, "不得跳过"):
            check_reports(self.root, "integration", self.config)

    def test_failure_node_is_detected(self):
        self.report(child="<failure/>")
        with self.assertRaisesRegex(ValueError, "失败或异常"):
            check_reports(self.root, "unit", self.config)

    def test_missing_unit_suite_fails(self):
        self.report("OtherTest")
        with self.assertRaisesRegex(ValueError, "必需测试未执行"):
            check_reports(self.root, "unit", self.config)

    def test_valid_integration_reports_pass(self):
        self.report()
        self.report("PgTest")
        self.assertEqual(2, len(check_reports(self.root, "integration", self.config)))

    def test_malformed_xml_fails(self):
        path = self.reports / "TEST-bad.xml"
        path.write_text("<broken", encoding="utf-8")
        with self.assertRaises(Exception):
            parse_junit(path)

    def test_doctype_is_rejected(self):
        path = self.reports / "TEST-bad.xml"
        path.write_text('<!DOCTYPE testsuite><testsuite tests="0"/>', encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "DTD"):
            parse_junit(path)

    def test_nested_suite_is_not_double_counted(self):
        path = self.reports / "TEST-nested.xml"
        path.write_text(
            '<testsuites><testsuite tests="1"><testsuite name="CoreTest" tests="1">'
            '<testcase classname="CoreTest"/></testsuite></testsuite></testsuites>',
            encoding="utf-8",
        )
        self.assertEqual(1, len(parse_junit(path)))

    def test_surefire_flattened_nested_cases_are_counted(self):
        self.report()
        path = self.reports / "TEST-Outer.xml"
        path.write_text(
            '<testsuite name="Outer" tests="0"><testcase classname="Outer$Inner" name="nested"/></testsuite>',
            encoding="utf-8",
        )
        config = {**self.config, "requiredIntegrationSuites": ["Outer"]}
        suites = check_reports(self.root, "integration", config)
        self.assertEqual(2, sum(suite.tests for suite in suites))

    def test_nested_case_failure_still_blocks_build(self):
        self.report()
        path = self.reports / "TEST-Outer.xml"
        path.write_text(
            '<testsuite name="Outer" tests="0"><testcase classname="Outer$Inner" '
            'name="nested"><failure/></testcase></testsuite>',
            encoding="utf-8",
        )
        with self.assertRaisesRegex(ValueError, "失败或异常"):
            check_reports(self.root, "integration", self.config)

    def test_unrelated_class_cannot_bypass_counter_validation(self):
        path = self.reports / "TEST-bad.xml"
        path.write_text(
            '<testsuite name="Outer" tests="0"><testcase classname="Unrelated"/></testsuite>', encoding="utf-8"
        )
        with self.assertRaisesRegex(ValueError, "数量不一致"):
            parse_junit(path)

    def test_common_coverage_at_threshold_passes(self):
        self.coverage()
        sources = read_coverage(self.root, self.config)
        self.assertEqual({1: True, 2: False}, sources[f"{self.module}/src/main/java/demo/Core.java"])

    def test_standard_jacoco_doctype_is_accepted_without_loading_it(self):
        self.coverage()
        path = self.root / self.module / "target/site/jacoco/jacoco.xml"
        declaration = '<!DOCTYPE report PUBLIC "-//JACOCO//DTD Report 1.1//EN" "report.dtd">'
        path.write_text(declaration + path.read_text(encoding="utf-8"), encoding="utf-8")
        self.assertTrue(read_coverage(self.root, self.config))

    def test_low_common_coverage_fails(self):
        self.coverage(6, 4)
        with self.assertRaisesRegex(ValueError, "行覆盖率未达标"):
            read_coverage(self.root, self.config)

    def test_missing_coverage_report_fails(self):
        with self.assertRaisesRegex(ValueError, "缺少 JaCoCo"):
            read_coverage(self.root, self.config)

    def test_patch_tracks_added_and_modified_executable_lines(self):
        file = f"{self.module}/src/main/java/demo/Core.java"
        patch = f"+++ b/{file}\n@@ -1 +1,2 @@\n+a\n+b\n@@ -9,1 +10,0 @@\n"
        self.assertEqual({file: {1, 2}}, parse_patch(patch))

    def test_quoted_patch_path_is_tracked(self):
        file = f"{self.module}/src/main/java/demo/My Class.java"
        patch = f'+++ "b/{file}"\n@@ -1 +1 @@\n+changed\n'
        self.assertEqual({file: {1}}, parse_patch(patch))

    def test_low_changed_coverage_fails(self):
        with self.assertRaisesRegex(ValueError, "行覆盖率未达标"):
            check_changed_coverage({"Core.java": {1, 2}}, {"Core.java": {1: True, 2: False}}, 0.6)

    def test_missing_changed_file_mapping_fails(self):
        with self.assertRaisesRegex(ValueError, "没有覆盖率映射"):
            check_changed_coverage({"New.java": {1}}, {}, 0.6)

    def test_non_executable_changes_do_not_count(self):
        check_changed_coverage({"Core.java": {3}}, {"Core.java": {1: True}}, 0.6)


if __name__ == "__main__":
    unittest.main()
