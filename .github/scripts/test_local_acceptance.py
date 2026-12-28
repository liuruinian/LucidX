"""Bind the actual rehearsal to the packaged payload without implying production approval."""

import sys
import unittest
import zipfile
from copy import deepcopy
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/release"))
import verify_local as gate


class LocalAcceptanceTest(unittest.TestCase):
    def setUp(self):
        self.release = {
            "scope": "local",
            "database": "PostgreSQL 16",
            "isolation": "ROW",
            "commit": "a" * 40,
            "sourceSha256": "c" * 64,
            "inventorySha256": "1" * 64,
            "images": {},
            "version": "0.1.0-SNAPSHOT",
            "dirty": True,
        }
        self.recovery = {
            "scope": "isolated-local-postgresql-row",
            "redisReplay": True,
            "config": {name: "4" * 64 for name in gate.IDS},
            "images": {},
            "fingerprint": {"rows": 1, "tables": 1, "sha256": "e" * 64},
        }
        self.cluster = {
            "scope": "kind-local",
            "images": {},
            "resources": 30,
            "alternate": "older",
            "reads": {"count": 11, "errors": 0},
            "network": {"frontendToBff": "allowed", "frontendToSystem": "denied"},
        }
        self.jars = {}
        for n, name in enumerate(sorted(gate.ROLES)):
            digest = "sha256:" + str(n) * 64
            image = {"imageID": digest, "ociDigest": digest, "payloadSha256": {"opt/lucidx/app.jar": "b" * 64}}
            self.release["images"][name] = image
            self.cluster["images"][name] = "local/" + name + "@" + digest
            self.recovery["images"][gate.key(name)] = digest
            if name != "frontend":
                self.jars[name.removeprefix("lucidx-")] = "b" * 64
        for step in ("upgrade", "rollback", "forward", "restore"):
            self.recovery[step] = {"schema": 15, "systemImage": self.recovery["images"]["LX_SYSTEM_IMAGE"]}
        self.recovery["rollback"]["systemImage"] = "sha256:" + "9" * 64
        self.recovery["restore"]["fingerprint"] = dict(self.recovery["fingerprint"])
        for step in ("rolling", "rollback", "eviction", "podLoss", "scale"):
            self.cluster[step] = {
                "minReady": 2,
                "peakConnections": 14,
                "peakDesired": 2,
                "nodes": 2,
                "maxSystemPods": 3,
                "pdb": {"lucidx-system": 1},
            }
        self.cluster["canary"] = {
            "rejected": "older",
            "probes": 2,
            "errors": 0,
            "reads": 1,
            "recovered": self.cluster["images"]["lucidx-system"],
        }
        self.cluster["scale"].update(peakDesired=3, restoredCpuPercent=70, reads=1, errors=0, hpa={"lucidx-system": 3})
        self.sample = {"ociDigest": "sha256:" + "7" * 64}
        self.cluster["images"]["lucidx-stock"] = "local/lucidx-stock@" + self.sample["ociDigest"]

    def test_recovery_uses_same_images_and_keeps_schema_and_data(self):
        gate.recovery(self.release, self.recovery)
        mutations = (
            ("images", "LX_BFF_IMAGE", "stale"),
            ("restore", "schema", 10),
            ("rollback", "systemImage", self.recovery["upgrade"]["systemImage"]),
            ("restore", "fingerprint", {"rows": 1, "tables": 1, "sha256": "0" * 64}),
        )
        for key, field, value in mutations:
            row = deepcopy(self.recovery)
            row[key][field] = value
            with self.subTest(field=field), self.assertRaises(ValueError):
                gate.recovery(self.release, row)
        with self.assertRaises(ValueError):
            gate.recovery(self.release, {**self.recovery, "redisReplay": False})

    def test_cluster_evidence_rejects_bad_rollout_saturation_or_mismatched_images(self):
        gate.kubernetes(self.release, self.cluster, self.sample)
        for key, field, value in (
            ("scale", "peakDesired", 4),
            ("eviction", "minReady", 0),
            ("rolling", "minReady", 1),
            ("reads", "errors", 1),
            ("reads", "count", 0),
            ("canary", "recovered", "other"),
            ("canary", "errors", 1),
            ("scale", "restoredCpuPercent", 1),
            ("podLoss", "peakConnections", 81),
            ("images", "frontend", "stale"),
            ("images", "lucidx-stock", "stale"),
        ):
            row = deepcopy(self.cluster)
            row[key][field] = value
            with self.subTest(key=key, field=field), self.assertRaises(ValueError):
                gate.kubernetes(self.release, row, self.sample)

    def test_no_acceptance_of_stale_performance_or_slow_or_partial_clean_build(self):
        gate.payloads(self.release, self.jars)
        with self.assertRaises(ValueError):
            gate.payloads(self.release, {**self.jars, "system": "e" * 64})
        build = {
            **self.release,
            "passed": True,
            "secondsThroughSmoke": 1700,
            "steps": [{"stage": k, "code": 0} for k in ("clone", "prerequisites", "build-to-smoke", "check-runtime")],
        }
        gate.clean_build(self.release, build)
        for field, value in (
            ("sourceSha256", "f" * 64),
            ("secondsThroughSmoke", 1800),
            ("secondsThroughSmoke", float("nan")),
            ("steps", []),
            ("passed", False),
        ):
            with self.subTest(field=field), self.assertRaises(ValueError):
                gate.clean_build(self.release, {**build, field: value})

    def test_suite_summary_against_incomplete_or_skipped_tests(self):
        totals = {"tests": 7, "failures": 0, "errors": 0, "skipped": 0}
        valid = {"mode": "unit", "totals": totals, "suites": [{**totals, "sha256": "5" * 64}]}
        gate.suites(valid, "unit")
        with self.assertRaises(ValueError):
            gate.suites({**valid, "passed": False}, "unit")
        for key, value in (
            ("mode", "integration"),
            ("totals", {**totals, "tests": 8}),
            ("totals", {**totals, "skipped": 1}),
            ("suites", []),
        ):
            with self.assertRaises(ValueError):
                gate.suites({**valid, key: value}, "unit")

    def test_incomplete_or_failed_required_job_remains_blocking(self):
        entry = {"command": "test", "exit": 0, "logSha256": "3" * 64}
        jobs = {key: dict(entry) for key in gate.JOBS}
        gate.jobs(jobs)
        for key in ("mixed", "soak", "codegen", "fixtures", "coverage", "recovery", "cluster"):
            self.assertIn(key, jobs)
            bad = deepcopy(jobs)
            bad[key]["exit"] = 1
            with self.assertRaises(ValueError):
                gate.jobs(bad)
            del bad[key]
            with self.assertRaises(ValueError):
                gate.jobs(bad)

    def test_scan_rejects_missing_tools_and_contradictory_finding(self):
        valid = {
            "severity": {"grype": {}, "trivy": {}},
            "packages": 10,
            "secrets": 0,
            "findings": [],
            "grype": "1.0",
            "trivy": "1.1",
            "syft": "1.2",
            "grypeDb": "2026-12-21T06:26:26Z",
        }
        gate.scan(valid)
        for item in (
            {"grype": ""},
            {"trivy": None},
            {"grypeDb": ""},
            {"packages": True},
            {"findings": [["grype", "example", "HIGH", "component", "1.2"]]},
            {"severity": {"trivy": {"HIGH": 0}, "grype": {"CRITICAL": 1}}},
        ):
            with self.subTest(change=item), self.assertRaises(ValueError):
                gate.scan({**valid, **item})

    def test_cold_summary_discloses_failed_repeats_even_when_the_last_job_passed(self):
        mixed = {"command": "load mixed", "runId": "2" * 10, "exit": 0}
        failed = {**mixed, "runId": "1" * 10, "exit": 1}
        manifest = {
            "jobs": {"mixed": mixed},
            "priorAttempts": [failed, {"command": "profile", "exit": 1, "runId": "3" * 10}],
        }
        history = {
            "1" * 10: {"kind": "failed", "runnerExit": 1, "mode": "mixed"},
            "3" * 10: {"kind": "diagnostic", "runnerExit": 1, "mode": "mixed"},
        }
        self.assertEqual(gate.cold_results(manifest, history, "2" * 10), {"passed": 1, "failed": 1})
        for wrong in (
            {},
            {**history, "1" * 10: {"kind": "diagnostic", "runnerExit": 1, "mode": "mixed"}},
            {**history, "1" * 10: {"kind": "repeat", "runnerExit": 0, "mode": "mixed"}},
        ):
            with self.assertRaises(ValueError):
                gate.cold_results(manifest, wrong, "2" * 10)
        with self.assertRaises(ValueError):
            gate.cold_results(manifest, history, "1" * 10)
        with self.assertRaises(ValueError):
            gate.cold_results({**manifest, "priorAttempts": [failed, failed]}, history, "2" * 10)

    def test_bom_and_export_must_belong_to_scanned_image(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "sbom").mkdir()
            (root / "oci").mkdir()
            role = "lucidx-stock"
            bom = root / "sbom/lucidx-stock.cdx.json"
            archive = root / "oci/lucidx-stock.tar"
            bom.write_bytes(b"bom")
            archive.write_bytes(b"image")
            item = {
                **self.sample,
                "scan": {"sbomSha256": gate.bundle.sha(bom)},
                "archiveSha256": gate.bundle.sha(archive),
                "imageID": "sha256:" + "2" * 64,
                "payloadSha256": {"opt/lucidx/app.jar": "c" * 64},
            }
            with patch("verify_local.supply.verify_oci", return_value=item["ociDigest"]):
                gate.image_files(root, role, item, "local-build")
                for changed in (
                    {"scan": {"sbomSha256": "a" * 64}},
                    {"archiveSha256": "b" * 64},
                    {"ociDigest": "sha256:" + "c" * 64},
                ):
                    with self.subTest(change=changed), self.assertRaises(ValueError):
                        gate.image_files(root, role, {**item, **changed}, "local-build")

    def test_clean_materialization_rejects_untrusted_or_inconsistent_archives_before_build(self):
        import rehearse_clean as clean

        with TemporaryDirectory() as directory:
            base = Path(directory)
            (base / "clone/.git").mkdir(parents=True)
            (base / "pom.xml").write_bytes(b"expected")
            with zipfile.ZipFile(base / "source.zip", "x") as archive:
                archive.writestr("pom.xml", b"expected")
            gate.bundle.write_json(base / "sources.json", {"pom.xml": gate.bundle.sha(base / "pom.xml")})
            source = {
                "sourceSha256": gate.bundle.sha(base / "source.zip"),
                "inventorySha256": gate.bundle.sha(base / "sources.json"),
            }
            with self.assertRaises(ValueError):
                clean.materialize(base, base / "clone", {**source, "sourceSha256": "0" * 64})
            self.assertFalse((base / "clone/pom.xml").exists())
            self.assertEqual(clean.materialize(base, base / "clone", source), 1)
            self.assertEqual((base / "clone/pom.xml").read_bytes(), b"expected")
            with self.assertRaises(ValueError):
                clean.materialize(base, base / "clone", source)
