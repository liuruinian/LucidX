"""Recheck archived observations without accepting exit codes as proof of measurements."""

import copy
import sys
import unittest

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/perf"))
import check_performance as gate


class EvidenceTest(unittest.TestCase):
    def setUp(self):
        self.reference = {
            "mode": "session",
            "bff": "old",
            "requests": 18000,
            "script": "script",
            "seconds": 10,
            "redis": {"set": 18000, "hset": 0},
            "profile": {"sampled": 156, "sessionJson": 23},
        }
        self.session = dict(
            self.reference,
            bff="now",
            redis={"set": 1, "hset": 0, "evalsha": 18003},
            profile={"sampled": 200, "sessionJson": 0},
        )
        self.stream = {
            "mode": "stream",
            "bff": "now",
            "script": "script",
            "concurrent": 6,
            "receivedMiB": 672,
            "samples": [{"directBytes": 10000, "heapMiB": 120} for _ in range(5)],
            "oversize": 502,
            "cancelled": True,
        }

    def test_original_file_is_the_pinned_report(self):
        self.assertEqual(gate.lane.ORIGINAL_SHA256, gate.load.fingerprint(gate.lane.ORIGINAL))

    def check_bff(self):
        gate.bff(self.reference, self.session, self.stream, "now")

    def test_rechecks_both_session_and_stream_against_same_artifact(self):
        self.check_bff()
        for target, key, value in [
            (self.stream, "receivedMiB", 671),
            (self.stream, "cancelled", False),
            (self.stream, "oversize", 200),
            (self.stream, "concurrent", 5),
            (self.stream, "bff", "old"),
            (self.stream, "samples", []),
            (self.session, "script", "different"),
            (self.session, "requests", 100),
            (self.session["profile"], "sampled", 0),
            (self.session["profile"], "sessionJson", 50),
            (self.session["redis"], "set", 17999),
            (self.session["redis"], "hset", float("nan")),
            (self.session["redis"], "evalsha", 0),
            (self.reference, "bff", "now"),
            (self.reference, "seconds", 0),
            (self.reference["redis"], "set", 0),
        ]:
            original = target[key]
            try:
                target[key] = value
                with self.subTest(key=key, value=value), self.assertRaises(ValueError):
                    self.check_bff()
            finally:
                target[key] = original

    def test_rejects_samples_gaps_and_missing_private_metrics_even_when_exit_is_zero(self):
        point = {"connections": 10, "redisClients": 12, "metrics": {}, "services": {}}
        for service in gate.load.SERVICES:
            point["services"][service] = {"threads": 41, "heapMiB": 32}
            point["metrics"][service] = {"directBytes": 8192, "jvm_threads_live_threads": 41}
            if service != "gateway":
                point["metrics"][service].update(
                    lucidx_audit_dead=0,
                    lucidx_audit_pending=0,
                    lucidx_audit_errors_total=0,
                    lucidx_audit_confirmed_total=10,
                )
        point["metrics"]["system"].update(
            hikaricp_connections=10,
            hikaricp_connections_active=2,
            hikaricp_connections_max=10,
            hikaricp_connections_pending=0,
        )
        points = [dict(copy.deepcopy(point), elapsed=30 * i) for i in range(61)]
        gate.resources(points)
        for invalid in (points[2:], points[:5] + points[15:]):
            with self.assertRaises(ValueError):
                gate.resources(invalid)
        points[30]["metrics"]["auth"].pop("lucidx_audit_confirmed_total")
        with self.assertRaises(ValueError):
            gate.resources(points)

    def test_audit_must_drain_every_source_within_window(self):
        observations = {
            "seconds": 4,
            "db": {
                "credentials": 4,
                "logins": 4,
                "bursts": 4,
                "exports": 4,
                "outbox": 0,
                "duplicates": 0,
                "unmatched": 0,
            },
            "sources": {},
        }
        for name in ("auth", "system", "bff"):
            observations["db"][name] = 20
            observations["sources"][name] = {"confirmed": 20, "errors": 0, "dead": 0, "pending": 0}
        counts = {k: {"count": 4} for k in gate.load.SCENARIOS}
        gate.audit(observations, counts)
        with self.assertRaises(ValueError):
            gate.audit(dict(observations, seconds=30), counts)
        observations["db"]["outbox"] = 1
        with self.assertRaises(ValueError):
            gate.audit(observations, counts)

    def test_canonical_archive_accepts_only_a_line_ending_change_in_the_original_reference(self):
        import hashlib
        from pathlib import Path
        from tempfile import TemporaryDirectory

        raw = b'{\r\n  "requests": 18000\r\n}'
        digest = hashlib.sha256(raw).hexdigest()
        with TemporaryDirectory() as folder:
            path = Path(folder) / "report.json"
            path.write_bytes(raw)
            self.assertEqual(digest, gate.original_reference(path, digest))
            path.write_bytes(raw.replace(b"\r\n", b"\n") + b"\n")
            self.assertEqual(digest, gate.original_reference(path, digest))
            path.write_bytes(path.read_bytes().replace(b"18000", b"18001"))
            with self.assertRaises(ValueError):
                gate.original_reference(path, digest)
