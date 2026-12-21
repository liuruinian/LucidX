"""Regression checks for the local benchmark's evidence and acceptance logic."""
import sys
import unittest

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/perf"))
from run_load import (measurements, compare, point_stats, command_counts, validate_target,
                      verify_soak)


class LoadEvidenceTest(unittest.TestCase):
    def summary(self, p95=100, p99=200, failures=0):
        metrics = {"business_failures": {"values": {"rate": failures, "passes": 0, "fails": 150}}}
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

    def test_soak_requires_duration_and_non_growing_resources(self):
        sample = {"connections": 12, "services": {name: {"heapMiB": 120, "threads": 42}
                  for name in ("system", "auth", "bff", "gateway")}}
        stable = [{**sample, "elapsed": i * 30} for i in range(61)]
        self.assertFalse(verify_soak(stable))
        self.assertTrue(verify_soak(stable[:30]))
        self.assertTrue(verify_soak([{**s, "connections": i} for i, s in enumerate(stable)]))
        self.assertTrue(verify_soak([{**s, "services": {n: {**v, "threads": i * 2}
                                    for n, v in sample["services"].items()}} for i, s in enumerate(stable)]))
