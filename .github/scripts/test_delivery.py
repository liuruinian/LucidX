"""Commercial promotion must not accidentally reuse local rehearsal evidence."""

import json
import re
import sys
import unittest
from copy import deepcopy
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

import yaml
from check_build_policy import DEFAULT_ROOT as ROOT

sys.path.insert(0, str(ROOT / "lucidx-deploy/release"))
import decision
import delivery
import registry


class DeliveryTests(unittest.TestCase):
    def test_ci_keeps_sanitized_backend_counts_on_failure_without_raw_report_directories(self):
        workflow = yaml.safe_load((ROOT / ".github/workflows/ci.yml").read_text(encoding="utf-8"))
        for mode in ("unit", "integration"):
            steps = workflow["jobs"]["backend_" + mode]["steps"]
            (check,) = (s for s in steps if "check_test_reports.py --mode " + mode in s.get("run", ""))
            self.assertIn('--evidence "$RUNNER_TEMP/' + mode + '.json"', check["run"])
            self.assertEqual(check["if"], "always()")
            (upload,) = (s for s in steps if s.get("with", {}).get("name") == "backend-" + mode + "-reports")
            self.assertEqual(upload["if"], "always()")
            self.assertEqual(upload["with"]["path"], "${{ runner.temp }}/" + mode + ".json")
            self.assertEqual(upload["with"]["if-no-files-found"], "error")
            self.assertNotIn("surefire-reports", json.dumps(steps))
            self.assertNotIn("site/jacoco", json.dumps(steps))

    def test_publisher_rejects_existing_tags_and_registry_auth_or_connection_errors(self):
        with patch("registry.subprocess.run") as call:
            response = call.return_value
            response.returncode = 1
            response.stderr = b"no such manifest: missing"
            registry.available("ghcr.io/example/test/frontend:sha-" + "c" * 40)
            for code, detail in [(0, b""), (1, b"unauthorized"), (1, b"network timeout")]:
                response.returncode, response.stderr = code, detail
                with self.assertRaises(ValueError):
                    registry.available("ghcr.io/example/test/frontend:sha-" + "c" * 40)

    def test_uploaded_digest_is_bound_to_the_scanned_image_configuration(self):
        sha = "sha256:" + "1" * 64
        identifier = "sha256:" + "2" * 64
        ref = "ghcr.io/example/test/frontend:sha-" + "a" * 40
        with patch("registry.supply.run") as run:
            run.side_effect = ["tag: digest: " + sha + " size: 725", "pulled", identifier]
            self.assertEqual(ref.split(":")[0] + "@" + sha, registry.push(ref, identifier))
            run.side_effect = ["tag: digest: " + sha + " size: 725", "pulled", sha]
            with self.assertRaises(ValueError):
                registry.push(ref, identifier)
            run.side_effect = ["1 layer uploaded"]
            with self.assertRaises(ValueError):
                registry.push(ref, identifier)

    def test_candidate_image_names_and_revisions_cannot_be_overridden(self):
        commit = "a" * 40
        registry = "ghcr.io/example/app"
        images, label = delivery.targets({"scope": "candidate", "commit": commit}, registry, "sha-" + commit)
        self.assertEqual(commit, label)
        self.assertEqual("ghcr.io/example/app/frontend:sha-" + commit, images["frontend"])
        self.assertEqual(5, len(images))
        for tag in ("latest", "sha-" + "b" * 40, "../x", "0.1"):
            with self.assertRaises(ValueError):
                delivery.targets({"scope": "candidate", "commit": commit}, registry, tag)
        for repo in ("", "localhost", "ghcr.io.example.org/root/app", "ghcr.io/name/../x", "ghcr.io/t/a:dev"):
            with self.assertRaises(ValueError):
                delivery.targets({"scope": "candidate", "commit": commit}, repo, "sha-" + commit)
        with self.assertRaises(ValueError):
            delivery.targets({"scope": "local", "commit": commit}, registry, "test")

    def test_missing_customer_proof_is_a_hard_stop_even_when_every_local_check_passes(self):
        release = {
            "scope": "candidate",
            "version": "1.0.0",
            "dirty": False,
            "commit": "1" * 40,
            "imagesSha256": "4" * 64,
            "sourceSha256": "2" * 64,
            "isolation": "ROW",
            "database": "PostgreSQL 16",
        }
        evidence = {
            "version": release["version"],
            "commit": release["commit"],
            "imagesSha256": "4" * 64,
            "sourceSha256": release["sourceSha256"],
            "checksumsSha256": "3" * 64,
            "checks": {x: {"status": "approved", "evidenceSha256": "f" * 64} for x in decision.REQUIRED},
        }
        self.assertIn("customerPilot", decision.REQUIRED)
        self.assertIn("legal", decision.REQUIRED)
        self.assertIn("security", decision.REQUIRED)
        self.assertIn("performance", decision.REQUIRED)
        decision.check(release, evidence, "3" * 64)
        for field in decision.REQUIRED:
            missing = deepcopy(evidence)
            missing["checks"].pop(field)
            with self.assertRaises(ValueError):
                decision.check(release, missing, "3" * 64)
        for key in ["commit", "version", "sourceSha256", "checksumsSha256", "imagesSha256"]:
            with self.assertRaises(ValueError):
                decision.check(release, {**evidence, key: "stale"}, "3" * 64)
        for key, value in (
            ("scope", "local"),
            ("dirty", True),
            ("version", "0.1.0-SNAPSHOT"),
            ("version", "1.0.0-rc.1"),
            ("isolation", "DATASOURCE"),
        ):
            with self.assertRaises(ValueError):
                decision.check({**release, key: value}, {**evidence, key: value}, "3" * 64)
        for status in ("local", "skipped", "blocked", "pending"):
            evidence["checks"]["customerPilot"]["status"] = status
            with self.assertRaises(ValueError):
                decision.check(release, evidence, "3" * 64)

    def test_gate_requires_independently_pinned_approval_envelope(self):
        with TemporaryDirectory() as temp:
            record = Path(temp) / "evidence.json"
            record.write_text("{}", encoding="utf-8")
            for expected in ("", "0" * 64, "invalid"):
                with self.assertRaises(ValueError):
                    decision.read_pinned(record, expected)

    def test_release_cannot_skip_quality_staging_smoke_approval_or_canary(self):
        workflow = ROOT / ".github/workflows/delivery.yml"
        raw = workflow.read_text(encoding="utf-8")
        value = yaml.safe_load(raw)
        self.assertEqual({"workflow_dispatch"}, set(value[True]))
        self.assertEqual({"contents": "read"}, value["permissions"])
        jobs = value["jobs"]
        self.assertEqual("./.github/workflows/ci.yml", jobs["quality"]["uses"])
        self.assertEqual("quality", jobs["candidate"]["needs"])
        self.assertEqual("candidate", jobs["staging"]["needs"])
        for stage, parent in (("canary", "staging"), ("production", "canary")):
            self.assertIn(parent, jobs[stage]["needs"])
            self.assertIn("candidate", jobs[stage]["needs"])
            self.assertIn("decision.py", json.dumps(jobs[stage]))
        for stage in ("staging", "canary", "production"):
            self.assertEqual(stage, jobs[stage]["environment"])
            self.assertIn("promote.py", json.dumps(jobs[stage]))
            self.assertNotIn("packages", jobs[stage].get("permissions", {}))
        for path in (workflow, workflow.with_name("ci.yml")):
            uses = re.findall(r"uses:\s+([^\s]+)", path.read_text(encoding="utf-8"))
            self.assertTrue(
                all(re.fullmatch(r"actions/[\w-]+@[a-f0-9]{40}", u) or u.startswith("./.github/") for u in uses)
            )
        self.assertNotIn("continue-on-error", raw)
        self.assertIn("github.ref_protected", raw)
        self.assertNotIn("secrets: inherit", raw)
