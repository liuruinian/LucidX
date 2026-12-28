"""Regression checks for the local benchmark's evidence and acceptance logic."""

import sys
import unittest

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/perf"))
from run_load import (
    command_counts,
    compare,
    measurements,
    point_stats,
    scrape_values,
    validate_target,
    verify_resources,
    verify_soak,
)


class LoadEvidenceTest(unittest.TestCase):
    def summary(self, p95=100, p99=200, failures=0):
        metrics = {
            "business_failures": {"values": {"rate": failures, "passes": 0, "fails": 150}},
            "http_req_failed": {"values": {"rate": 0}},
        }
        for name in ("login", "session", "list", "permission", "audit", "audit_burst", "export"):
            metrics["lx_" + name] = {"values": {"p(95)": p95, "p(99)": p99, "count": 120}}
        return {"metrics": metrics}

    def test_regression_compares_both_percentiles_and_rejects_missing_evidence(self):
        baseline = measurements(self.summary())
        self.assertFalse(compare(baseline, measurements(self.summary(110, 220))))
        self.assertTrue(compare(baseline, measurements(self.summary(111, 210))))
        self.assertTrue(compare(baseline, measurements(self.summary(105, 225))))
        self.assertTrue(compare(baseline, measurements(self.summary(failures=0.001))))
        missing = self.summary()
        del missing["metrics"]["lx_export"]
        with self.assertRaises(ValueError):
            measurements(missing)

    def test_rejects_invalid_baseline_percentiles_and_damaged_sample_windows(self):
        baseline = measurements(self.summary())
        for invalid in (None, float("nan"), float("inf"), 0, -1, True):
            suspect = measurements(self.summary())
            suspect["scenarios"]["session"]["p(95)"] = invalid

            with self.assertRaises(ValueError):
                compare(suspect, baseline)

        for invalid in (float("nan"), False, -1):
            with self.assertRaises(ValueError):
                measurements(self.summary(failures=invalid))

        points = [
            {
                "connections": 8,
                "elapsed": i * 30,
                "services": {n: {"threads": 50, "heapMiB": 160} for n in ("system", "auth", "gateway", "bff")},
            }
            for i in range(61)
        ]
        points[20]["elapsed"] = points[19]["elapsed"]

        self.assertTrue(verify_soak(points))

    def test_require_real_http_evidence_and_complete_rate_probe(self):
        sample = self.summary()
        sample["metrics"]["http_req_failed"]["values"]["rate"] = 0.001
        self.assertTrue(compare(measurements(self.summary()), measurements(sample)))
        for invalid in (None, False, float("nan"), float("inf"), -1, 2):
            sample["metrics"]["http_req_failed"]["values"]["rate"] = invalid
            with self.assertRaises(ValueError):
                measurements(sample)

    def test_rate_probe_requires_exactly_eighteen_responses_and_both_outcomes(self):
        from run_load import verify_rate

        self.assertFalse(verify_rate({"rate_accepted": 3, "rate_limited": 15}))
        for ok, rejected in ((0, 18), (18, 0), (2, 15), (3, 16), (True, 17), (1.5, 16.5)):
            self.assertTrue(verify_rate({"rate_accepted": ok, "rate_limited": rejected}))

    def test_never_use_user_supplied_external_hosts(self):
        self.assertEqual("http://127.0.0.1:12345", validate_target(12345))
        for invalid in ("localhost", "example.invalid", 0, -1, 65536):
            with self.assertRaises(ValueError):
                validate_target(invalid)

    def test_redis_and_jvm_diagnostics_are_numeric_only(self):
        raw = "cmdstat_set:calls=42,usec=60\ncmdstat_get:calls=21,usec=2\n"
        self.assertEqual(42, command_counts(raw)["set"])
        sample = point_stats("garbage-first heap total 65536K, used 26624K", '"worker" #1\n"other" #2')
        self.assertEqual(26, sample["heapMiB"])
        self.assertEqual(2, sample["threads"])
        self.assertNotIn("worker", str(sample))

    def test_scraper_only_retains_selected_numeric_metrics(self):
        raw = (
            "# TYPE hikaricp_connections gauge\n"
            'hikaricp_connections{pool="untrusted"} 6.0\n'
            'hikaricp_connections_active{pool="untrusted"} 3\n'
            'hikaricp_connections_pending{pool="untrusted"} 0\n'
            'hikaricp_connections_max{pool="untrusted"} 10\n'
            "lucidx_audit_dead 0\nlucidx_audit_pending 1.0\n"
            "lucidx_audit_confirmed_total 40.0\nlucidx_audit_errors_total 0.0\n"
            "jvm_threads_live_threads 49.0\n"
            'jvm_buffer_memory_used_bytes{id="direct"} 1024.0\n'
            'jvm_buffer_memory_used_bytes{id="mapped"} 4096.0\n'
            'unsafe_label{user="untrusted"} 1.0\n'
        )

        values = scrape_values("system", raw)

        self.assertEqual(6, values["hikaricp_connections"])
        self.assertEqual(1, values["lucidx_audit_pending"])
        self.assertEqual(1024, values["directBytes"])
        self.assertNotIn("untrusted", str(values))
        for broken in (raw.replace("6.0", "NaN"), raw.replace(" 49.0", " -1"), raw + raw, ""):
            with self.assertRaises(ValueError):
                scrape_values("system", broken)

    def test_missing_metrics_growth_saturation_and_dead_letters_fail_soak(self):
        values = {
            "hikaricp_connections": 8,
            "hikaricp_connections_max": 10,
            "hikaricp_connections_pending": 0,
            "hikaricp_connections_active": 3,
            "lucidx_audit_dead": 0,
            "lucidx_audit_pending": 1,
            "lucidx_audit_errors_total": 0,
            "lucidx_audit_confirmed_total": 2,
            "directBytes": 2048,
            "jvm_threads_live_threads": 99,
        }
        services = {name: {**values} for name in ("system", "auth", "bff", "gateway")}
        points = [{"metrics": services, "redisClients": 14} for _ in range(61)]
        self.assertFalse(verify_resources(points))

        for key, value in (
            ("hikaricp_connections_pending", 1),
            ("hikaricp_connections", 11),
            ("lucidx_audit_dead", 1),
            ("lucidx_audit_pending", 800),
            ("directBytes", 160 * 1024**2),
            ("jvm_threads_live_threads", 180),
        ):
            changed = {**services, "system": {**values, key: value}}
            growth = points[:40] + [{"metrics": changed, "redisClients": 14} for _ in range(21)]

            self.assertTrue(verify_resources(growth), key)
        self.assertTrue(verify_resources([{**value, "redisClients": 8 + i} for i, value in enumerate(points)]))
        self.assertTrue(verify_resources([{}]))

    def test_post_load_audit_requires_all_sources_and_exact_receipts(self):
        from run_load import verify_audit

        counts = {"login": 11, "audit_burst": 60, "export": 20}
        scenarios = {name: {"count": count} for name, count in counts.items()}
        totals = {"system": 80, "auth": 33, "bff": 11}
        confirmed = {name: {"confirmed": total, "pending": 0, "dead": 0, "errors": 0} for name, total in totals.items()}
        db = {
            **totals,
            "credentials": 11,
            "logins": 11,
            "bursts": 60,
            "exports": 20,
            "unmatched": 0,
            "outbox": 0,
            "duplicates": 0,
        }
        self.assertEqual([], verify_audit(scenarios, db, confirmed))
        for field in db:
            with self.subTest(field=field):
                self.assertTrue(verify_audit(scenarios, {**db, field: db[field] + 1}, confirmed))
        for source, values in confirmed.items():
            for field in values:
                with self.subTest(source=source, field=field):
                    changed = {**confirmed, source: {**values, field: values[field] + 1}}
                    self.assertTrue(verify_audit(scenarios, db, changed))

    def test_soak_requires_duration_and_non_growing_resources(self):
        sample = {
            "connections": 12,
            "services": {name: {"heapMiB": 120, "threads": 42} for name in ("system", "auth", "bff", "gateway")},
        }
        stable = [{**sample, "elapsed": i * 30} for i in range(61)]
        self.assertFalse(verify_soak(stable))
        self.assertTrue(verify_soak(stable[:30]))
        self.assertTrue(verify_soak([{**s, "connections": i} for i, s in enumerate(stable)]))
        self.assertTrue(
            verify_soak(
                [
                    {**s, "services": {n: {**v, "threads": i * 2} for n, v in sample["services"].items()}}
                    for i, s in enumerate(stable)
                ]
            )
        )
