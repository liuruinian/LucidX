"""The memory and CPU check must fail on missing measurements and truncation."""

import sys
import unittest
from io import BytesIO

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/perf"))
from verify_bff import MIB, TRANSFER_BYTES, check_transfer, stream_overrides, summarize_profile, validate_memory


class BffPerformanceTest(unittest.TestCase):
    def test_profile_counts_only_session_serialization_stacks(self):
        raw = """
jdk.ExecutionSample {
  stackTrace = [
    com.fasterxml.jackson.databind.ObjectMapper.writeValueAsString(Object)
    com.lucidx.bff.auth.BffSessionService.save()
  ]
}

jdk.ExecutionSample {
  stackTrace = [
    com.fasterxml.jackson.core.JsonParser.nextToken()
    com.lucidx.bff.web.BffAuthController.session()
  ]
}

jdk.ExecutionSample {
  stackTrace = [
    com.lucidx.bff.auth.BffSessionService.touch()
  ]
}
"""
        result = summarize_profile(raw)

        self.assertEqual({"sampled": 3, "jackson": 2, "sessionJson": 1}, result)
        with self.assertRaises(ValueError):
            summarize_profile("")

    def test_jackson3_frames_in_session_hash_are_also_counted(self):
        stack = """
jdk.ExecutionSample {
  stackTrace = [
    tools.jackson.databind.json.JsonMapper.readValue(String)
    com.lucidx.bff.auth.BffSessionHash.read()
  ]
}
"""
        self.assertEqual({"sampled": 1, "jackson": 1, "sessionJson": 1}, summarize_profile(stack))

    def test_bound_and_integrity_are_independent_of_a_successful_http_status(self):
        self.assertEqual(7, check_transfer(BytesIO(b"xxxxxxx"), 7))
        for content in (b"x", b"xxxxxxz", b"xxxxxxxx"):
            with self.assertRaises(ValueError):
                check_transfer(BytesIO(content), 7)

        stable = [{"heapMiB": 148, "directBytes": 12 * MIB} for _ in range(5)]

        self.assertGreater(TRANSFER_BYTES * 6, 512 * MIB)
        self.assertIsNone(validate_memory(stable))
        for invalid in (
            [],
            stable[:1],
            stable + [{"heapMiB": 480, "directBytes": 10}],
            stable + [{"heapMiB": 50, "directBytes": 256 * MIB}],
        ):
            with self.assertRaises(ValueError):
                validate_memory(invalid)

    def test_stream_server_replaces_only_disposable_system_destination(self):
        options = stream_overrides(24567)
        routes = options["gateway"]["spring.cloud.gateway.server.webflux.routes"]
        uris = {route["id"]: route["uri"] for route in routes}

        self.assertEqual("http://127.0.0.1:24567", uris["lucidx-system"])
        self.assertEqual("lb://lucidx-auth", uris["lucidx-auth"])
        self.assertEqual("lb://lucidx-bff", uris["lucidx-bff"])
        with self.assertRaises(ValueError):
            stream_overrides("external.invalid")
