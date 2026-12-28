"""The no-network driver must not weaken the existing performance gates."""

import copy
import sys
import unittest
from pathlib import Path

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/perf"))
import run_colocated as lane
from run_load import SCENARIOS


class ColocatedTest(unittest.TestCase):
    def setUp(self):
        self.base = dict(
            mode="mixed",
            vus=5,
            seconds=120,
            failures=[],
            exit=0,
            failureRate=0,
            httpFailureRate=0,
            inputs={"platform.js": "a", "fixtures.sql": "b"},
            scenarios={n: {"p(95)": 10, "p(99)": 20, "count": 100} for n in SCENARIOS},
        )
        self.matched = dict(
            copy.deepcopy(self.base),
            role="reference",
            commit=lane.CONTROL,
            postgres={"fsync": "on", "synchronous_commit": "on", "wal_sync_method": "fdatasync"},
            runtime={"jdk": "java", "redis": "redis"},
            k6="k6",
        )
        self.now = dict(copy.deepcopy(self.matched), role="candidate", commit="new")

    def test_must_meet_both_baselines_independently(self):
        self.assertEqual([], lane.regressions(self.base, self.matched, self.now))
        self.now["scenarios"]["session"]["p(99)"] = 22.01
        self.assertEqual(2, len(lane.regressions(self.base, self.matched, self.now)))
        self.matched["scenarios"]["session"]["p(99)"] = 30
        self.assertIn("original", lane.regressions(self.base, self.matched, self.now)[0])
        self.base["scenarios"]["session"]["p(99)"] = 30
        self.matched["scenarios"]["session"]["p(99)"] = 18
        self.assertIn("matched", lane.regressions(self.base, self.matched, self.now)[0])

    def test_legacy_cannot_be_submitted_as_the_candidate_or_mixed_with_other_inputs(self):
        for field, value in [
            ("commit", "other"),
            ("vus", 4),
            ("seconds", 30),
            ("mode", "rate"),
            ("exit", 1),
            ("inputs", {}),
            ("runtime", {}),
            ("role", "candidate"),
            ("failures", ["error"]),
            ("httpFailureRate", 0.001),
            ("k6", "other"),
        ]:
            with self.subTest(field=field), self.assertRaises(ValueError):
                lane.regressions(self.base, dict(self.matched, **{field: value}), self.now)
        with self.assertRaises(ValueError):
            lane.regressions(self.base, self.matched, self.matched)

    def test_network_only_shares_a_new_opaque_container_id(self):
        for name in ("host", "", "bridge", "container:test", "-v", "abcd", "a" * 65, "A" * 64):
            with self.assertRaises(ValueError):
                lane.network(name)
        self.assertEqual("none", lane.network(None))
        self.assertEqual("container:" + "a" * 64, lane.network("a" * 64))

    def test_service_settings_only_copy_whitelisted_yaml_and_application_variables(self):
        env, files = lane.service_settings("bff", Path(DEFAULT_ROOT), lane.credentials())
        for key in ("PATH", "HOME", "JAVA_HOME", "USERPROFILE", "TEMP", "HTTP_PROXY", "DOCKER_HOST"):
            self.assertNotIn(key, env)
        self.assertEqual({"application-common.yaml", "shared-redis.yaml", "lucidx-bff.yaml"}, {p.name for p in files})
        self.assertNotIn(str(DEFAULT_ROOT), env["SPRING_APPLICATION_JSON"])
        self.assertIn("file:/tmp/lucidx-bff.yaml", env["SPRING_APPLICATION_JSON"])
        with self.assertRaises(ValueError):
            lane.service_settings("../../untrusted", Path(DEFAULT_ROOT), lane.credentials())

    def test_duration_and_identity_must_agree(self):
        for mode, seconds in (("mixed", 1), ("reference", 1800), ("soak", 1799), ("anything", 120)):
            with self.assertRaises(ValueError):
                lane.duration(mode, seconds)
        self.assertEqual(1800, lane.duration("soak", None))
        self.assertEqual(120, lane.duration("reference", None))

    def test_reject_remote_docker_even_with_context_override(self):
        for value in ("tcp://localhost:2375", "ssh://remote", "npipe:////server/pipe/docker", "", "unix://host"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                lane.local_engine.validate(value)
        for value in ("unix:///var/run/docker.sock", "npipe:////./pipe/dockerDesktopLinuxEngine"):
            lane.local_engine.validate(value)

    def test_reject_malformed_paired_measurements_and_metadata(self):
        for field, value in [("httpFailureRate", float("nan")), ("failureRate", -0.1), ("seconds", None)]:
            with self.subTest(field=field), self.assertRaises(ValueError):
                lane.regressions(self.base, self.matched, dict(self.now, **{field: value}))
        for entry in (self.matched, self.now):
            entry["scenarios"]["session"]["count"] = 0
            with self.assertRaises(ValueError):
                lane.regressions(self.base, self.matched, self.now)
            entry["scenarios"]["session"]["count"] = 100

    def test_control_cannot_replace_an_earlier_failed_reference(self):
        self.assertEqual([], lane.reference_errors(self.matched))
        self.assertTrue(lane.reference_errors(dict(self.matched, exit=1)))
        self.assertTrue(lane.reference_errors(dict(self.matched, failureRate=0.001)))
        self.assertTrue(lane.reference_errors(dict(self.matched, httpFailureRate=0.1)))

    def test_archived_windows_baseline_predates_http_failure_rate_field(self):
        import json

        original = json.loads(lane.ORIGINAL.read_text(encoding="utf-8"))
        self.assertNotIn("httpFailureRate", original)
        self.matched["inputs"] = self.now["inputs"] = original["inputs"]
        self.matched["scenarios"] = self.now["scenarios"] = original["scenarios"]
        self.assertEqual([], lane.regressions(original, self.matched, self.now))
        del self.matched["httpFailureRate"]
        with self.assertRaises(ValueError):
            lane.regressions(original, self.matched, self.now)

    def test_durability_is_checked_in_database_and_only_synchronous_methods_are_accepted(self):
        for mode in ("fdatasync", "open_datasync", "fsync"):
            self.assertEqual(
                {"fsync": "on", "synchronous_commit": "on", "wal_sync_method": mode},
                lane.confirm_durability(mode, "on\non\n" + mode),
            )
        for method, status in (
            ("off", "on\non\noff"),
            ("fdatasync", "off\non\nfdatasync"),
            ("open_datasync", "on\noff\nopen_datasync"),
            ("fsync", "on\non\nfdatasync"),
        ):
            with self.subTest(method=method, status=status), self.assertRaises(ValueError):
                lane.confirm_durability(method, status)

    def test_only_matched_durable_configuration_can_be_used_as_reference(self):
        settings = {"fsync": "on", "synchronous_commit": "on", "wal_sync_method": "open_datasync"}
        other = dict(settings, wal_sync_method="fdatasync")
        newer = dict(self.now, postgres=settings)
        with self.assertRaises(ValueError):
            lane.regressions(self.base, self.matched, newer)
        with self.assertRaises(ValueError):
            lane.regressions(self.base, dict(self.matched, postgres=other), newer)
        self.assertEqual([], lane.regressions(self.base, dict(self.matched, postgres=settings), newer))

    def test_limit_pool_experiment_to_isolated_system_and_verify_effective_maximum(self):
        env, _ = lane.service_settings("system", DEFAULT_ROOT, lane.credentials(), pool=18)
        self.assertEqual("18", env["DB_POOL_MAX"])
        other, _ = lane.service_settings("auth", DEFAULT_ROOT, lane.credentials(), pool=18)
        self.assertNotIn("DB_POOL_MAX", other)
        with self.assertRaises(ValueError):
            lane.service_settings("system", DEFAULT_ROOT, lane.credentials(), pool=200)
        point = {"metrics": {"system": {"hikaricp_connections_max": 18}}}
        self.assertEqual([], lane.verify_pool([point], 18))
        self.assertTrue(lane.verify_pool([point], 10))
        self.assertTrue(lane.verify_pool([], 18))

    def test_group_commit_is_a_separate_paired_experiment_and_checked_with_show(self):
        self.assertEqual(("0", "5"), lane.commit_settings(False, "0\n5"))
        self.assertEqual(("372", "1"), lane.commit_settings(True, "372\n1"))
        for raw in ("372\n5", "0\n1", "1000\n1", "", "372"):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                lane.commit_settings(True, raw)
        grouped = dict(self.now["postgres"], commit_delay="372", commit_siblings="1")
        with self.assertRaises(ValueError):
            lane.regressions(self.base, self.matched, dict(self.now, postgres=grouped))
