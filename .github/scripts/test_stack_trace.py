"""Validate trace checks against synthetic logs without revealing request contents."""

import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/scripts"))
from run_local_stack import CONFIG, container, has_trace, redis_settings, require_trace


class StackTraceTest(unittest.TestCase):
    trace = "4bf92f3577b34da6a3ce929d0e0e4736"

    @patch("run_local_stack.time.sleep")
    @patch("run_local_stack.run")
    def test_waits_for_a_real_loopback_mapping_before_returning_container(self, run, sleep):
        stack = Mock()
        run.side_effect = ["fixture", "", "127.0.0.1:26301"]

        self.assertEqual(("fixture", "26301"), container(stack, 5432, "fixture"))
        stack.callback.assert_called_once()
        sleep.assert_called_once()

        for public in ("0.0.0.0:5432", "127.0.0.1:99999", "bad-port", "127.0.0.1:5432\n0.0.0.0:5432"):
            run.side_effect = ["fixture", public]
            with self.assertRaises(RuntimeError):
                container(stack, 5432, "fixture")

    def test_topology_replacement_has_no_stale_cluster_nodes_and_preserves_pool_settings(self):
        import yaml

        original = yaml.safe_load((CONFIG / "shared-redis.yaml").read_text(encoding="utf-8"))
        for topology in ("single", "sentinel"):
            result = redis_settings(topology, "24100")
            redis = result["spring"]["data"]["redis"]

            self.assertNotIn("cluster", redis)
            self.assertEqual(original["spring"]["data"]["redis"]["lettuce"], redis["lettuce"])
            self.assertEqual(original["lucidx"], result["lucidx"])
            if topology == "sentinel":
                self.assertEqual(["127.0.0.1:24100"], redis["sentinel"]["nodes"])
                self.assertNotIn("host", redis)
            else:
                self.assertEqual("127.0.0.1", redis["host"])
                self.assertEqual(24100, redis["port"])
                self.assertNotIn("sentinel", redis)

        for topology, port in (("other", "123"), ("single", "-1"), ("sentinel", "65536")):
            with self.assertRaises(ValueError):
                redis_settings(topology, port)

    def test_rejects_forged_missing_or_multiple_values(self):
        self.assertEqual(self.trace, require_trace(self.trace))
        for invalid in (None, "", self.trace + ", " + self.trace, "0" * 32, "a" * 32, "b" * 32, "not-a-trace"):
            with self.assertRaises(RuntimeError):
                require_trace(invalid)

    def test_matches_json_request_log_and_verified_tenant_together(self):
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / "app.log"
            sample = {"message": "HTTP_REQUEST status=200", "traceId": self.trace, "tenantCode": "fixture"}
            path.write_text("banner\n" + json.dumps(sample) + "\n", encoding="utf-8")

            self.assertTrue(has_trace(path, self.trace, "fixture"))
            self.assertFalse(has_trace(path, self.trace, "other"))
            self.assertFalse(has_trace(path, "0" * 32))

            path.write_text(json.dumps({**sample, "message": "unrelated"}), encoding="utf-8")

            self.assertFalse(has_trace(path, self.trace, "fixture"))
