"""Locked, signed runtime updates do not require network access during Docker RUN."""

import json
import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/scripts"))
import runtime_lock


class RuntimeTest(unittest.TestCase):
    def test_rejects_untrusted_path_or_hash(self):
        for name, digest in [("../escape.apk", "1" * 64), ("busybox-1.0-r0.apk", "bad")]:
            with self.assertRaises(ValueError):
                runtime_lock.check(name, digest)

    def test_damaged_or_missing_offline_package_fails_closed(self):
        with TemporaryDirectory() as temp:
            cache = Path(temp)
            with self.assertRaises(FileNotFoundError):
                with runtime_lock.context(cache):
                    self.fail("accepted missing file")
            for name in json.loads(runtime_lock.LOCK.read_text(encoding="utf-8")):
                (cache / name).write_bytes(b"invalid")
            with self.assertRaises(ValueError):
                with runtime_lock.context(cache):
                    self.fail("accepted damaged file")

    def test_only_offline_signature_checked_updates(self):
        for path in (DEFAULT_ROOT / "lucidx-deploy/docker/Dockerfile.service", DEFAULT_ROOT / "lucidx-fe/Dockerfile"):
            body = path.read_text(encoding="utf-8")
            self.assertIn("from=runtime_patches", body)
            self.assertIn("apk --no-network verify", body)
            self.assertIn("apk --no-network add --no-cache", body)
            self.assertNotIn("--allow-untrusted", body)

    def test_service_image_removes_build_only_vulnerable_packages(self):
        packages = json.loads(runtime_lock.LOCK.read_text(encoding="utf-8"))
        self.assertIn("libexpat-2.11.0-r0.apk", packages)
        self.assertNotIn("sqlite-libs-3.54.1-r1.apk", packages)
        body = (DEFAULT_ROOT / "lucidx-deploy/docker/Dockerfile.service").read_text(encoding="utf-8")
        self.assertIn("apk del --no-network gnupg sqlite-libs coreutils", body)


if __name__ == "__main__":
    unittest.main()
