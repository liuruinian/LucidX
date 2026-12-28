"""Stream PostgreSQL custom archives. Restore trusted, independently verified input to a new DB only."""

import argparse
import hashlib
import hmac
import os
import re
import subprocess
from pathlib import Path

import local_engine

IDENTIFIER = re.compile(r"[a-z][a-z0-9_]{0,62}")


def database(name):
    if not IDENTIFIER.fullmatch(name) or name in ("postgres", "template0", "template1"):
        raise ValueError("Provide a non-reserved database identifier")
    return name


class Postgres:
    def __init__(self, *, service=None, local=None, timeout=3600):
        if bool(service) == bool(local) or not 5 <= timeout <= 86400:
            raise ValueError("Specify one connection and a bounded timeout")
        self.timeout = timeout
        self.prefix = []
        self.env = os.environ.copy()
        if local:
            local_engine.require()
            if not re.fullmatch("[a-f0-9]{64}", local):
                raise ValueError("Expected the owned PostgreSQL container ID")
            self.prefix = ["docker", "exec", "-i", "-e", "PGUSER=postgres", local]
        else:
            if not IDENTIFIER.fullmatch(service):
                raise ValueError("Expected a libpq service name")
            self.env = {
                k: v
                for k, v in self.env.items()
                if not k.startswith("PG") or k in ("PGSERVICEFILE", "PGPASSFILE", "PGSYSCONFDIR")
            }
            self.env.update(PGSERVICE=service, PGCONNECT_TIMEOUT="10", PGAPPNAME="lucidx-archive")

    def run(self, *args, stdin=None, stdout=None):
        try:
            subprocess.run(
                [*self.prefix, *args],
                stdin=stdin or subprocess.DEVNULL,
                stdout=stdout or subprocess.DEVNULL,
                stderr=subprocess.PIPE,
                env=self.env,
                timeout=self.timeout,
                check=True,
            )
        except (OSError, subprocess.SubprocessError):
            raise RuntimeError(f"{args[0]} failed. Stop and inspect restricted PostgreSQL operator logs.") from None


def digest(handle):
    handle.seek(0)
    if handle.read(5) != b"PGDMP":
        raise ValueError("This is not a PostgreSQL custom archive")
    handle.seek(0)
    result = hashlib.file_digest(handle, "sha256").hexdigest()
    handle.seek(0)
    return result


def backup(server, source, path):
    database(source)
    with os.fdopen(
        os.open(path, os.O_RDWR | os.O_CREAT | os.O_EXCL | getattr(os, "O_BINARY", 0), 0o600), "w+b"
    ) as handle:
        try:
            server.run(
                "pg_dump",
                "--no-password",
                "--format=custom",
                "--no-owner",
                "--no-privileges",
                "--lock-wait-timeout=15s",
                "--dbname=" + source,
                stdout=handle,
            )
            os.fsync(handle.fileno())
            return digest(handle)
        except BaseException:
            # A partial dump must not look valid to restore automation.
            handle.truncate(0)
            raise


def restore(server, target, path, sha256):
    database(target)
    if not re.fullmatch("[0-9a-f]{64}", sha256) or path.is_symlink() or not path.is_file():
        raise ValueError("A trusted digest and regular file are required")
    with path.open("rb") as handle:
        if not hmac.compare_digest(digest(handle), sha256):
            raise ValueError("Archive checksum mismatch")
        server.run("pg_restore", "--list", stdin=handle)
        handle.seek(0)
        server.run(
            "createdb", "--no-password", "--maintenance-db=postgres", "--template=template0", "--encoding=UTF8", target
        )
        server.run(
            "pg_restore",
            "--no-password",
            "--single-transaction",
            "--exit-on-error",
            "--no-owner",
            "--no-privileges",
            "--dbname=" + target,
            stdin=handle,
        )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("backup", "restore"))
    parser.add_argument("--service", required=True, help="Protected libpq service profile. Use PGPASSFILE.")
    parser.add_argument("--database", required=True)
    parser.add_argument("--archive", type=Path, required=True)
    parser.add_argument("--sha256", help="Independent authenticated digest for trusted restore input")
    parser.add_argument("--timeout", type=int, default=3600)
    args = parser.parse_args()
    server = Postgres(service=args.service, timeout=args.timeout)
    if args.action == "backup":
        print("SHA256", backup(server, args.database, args.archive))
    else:
        if not args.sha256:
            parser.error("Restoration requires --sha256")
        restore(server, args.database, args.archive, args.sha256)
        print("Restored to a new database. Check Flyway, privileges and business invariants before cutover.")


if __name__ == "__main__":
    main()
