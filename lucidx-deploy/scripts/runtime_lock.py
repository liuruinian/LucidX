"""Prepare an isolated BuildKit context of signed Alpine 3.24 security updates for linux/amd64."""

import hashlib
import json
import os
import re
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import urlopen

LOCK = Path(__file__).resolve().parents[1] / "docker/alpine-3.24-amd64.lock.json"
ORIGIN = "https://dl-cdn.alpinelinux.org/alpine/v3.24/main/x86_64/"
MAX_BYTES = 8 * 1024 * 1024


def check(name, digest):
    if not re.fullmatch(r"[a-z0-9_-]+-[0-9.]+-r[0-9]+\.apk", name) or not re.fullmatch(r"[0-9a-f]{64}", digest):
        raise ValueError("Invalid Alpine package lock")


@contextmanager
def context(offline=None):
    cache = offline or os.getenv("LX_APK_DIR")
    with TemporaryDirectory(prefix="lx-verified-") as temp:

        def fetch(entry):
            name, digest = entry
            check(name, digest)
            source = (Path(cache) / name).open("rb") if cache else urlopen(ORIGIN + name, timeout=45)
            with source:
                data = source.read(MAX_BYTES + 1)
            if len(data) > MAX_BYTES or hashlib.sha256(data).hexdigest() != digest:
                raise ValueError(f"Runtime checksum mismatch for {name}")
            (Path(temp) / name).write_bytes(data)

        packages = json.loads(LOCK.read_text(encoding="utf-8"))
        with ThreadPoolExecutor(max_workers=4) as pool:
            list(pool.map(fetch, packages.items()))
        yield ["--platform=linux/amd64", "--build-context", "runtime_patches=" + temp]
