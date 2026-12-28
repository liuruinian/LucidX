"""Exercise release inputs without starting Docker or reading local credentials."""

import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/scripts"))
import cloud


class CloudTests(unittest.TestCase):
    def test_require_immutable_repository_and_digest(self):
        cloud.image("registry.example.org:5000/lucidx/auth@sha256:" + "0" * 64)
        for bad in (
            "lucidx/auth",
            "lucidx/auth:latest",
            "lucidx/auth@sha256:wrong",
            "org/image:rc@sha256:" + "9" * 64,
            "UPPER case/img@sha256:" + "2" * 64,
        ):
            with self.assertRaises(ValueError):
                cloud.image(bad)

    def test_missing_empty_or_line_terminated_credentials_are_rejected(self):
        with TemporaryDirectory() as td:
            path = Path(td) / "test"
            with self.assertRaises(ValueError):
                cloud.secret(path)
            for data in (b"", b"example\n", b"xx\x00xx", b" " * 6, b"a" * 65537):
                path.write_bytes(data)
                with self.assertRaises(ValueError):
                    cloud.secret(path)

    def test_plain_credentials_inside_compose_env_file_are_rejected(self):
        template = (DEFAULT_ROOT / "lucidx-deploy/cloud.env.example").read_text(encoding="utf-8")
        cloud.check_plaintext(template)
        for assignment in ("DB_PASSWORD=fixture", "export NACOS_PASSWORD =x", "APISIX_ADMIN_KEY=unsafe"):
            with self.assertRaises(ValueError):
                cloud.check_plaintext(template + assignment + "\n")
