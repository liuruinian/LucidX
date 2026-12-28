"""Never restore on top of an existing database or execute a dump before digest verification."""

import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/scripts"))
import pg_archive as pg


class Fake:
    def __init__(self):
        self.calls = []

    def run(self, *args, stdin=None, stdout=None):
        self.calls.append(args)
        if stdout:
            stdout.write(b"PGDMPfixture")
        if args[0] == "pg_restore":
            self.data = stdin.read()


class ArchiveTests(unittest.TestCase):
    def test_restore_requires_validated_non_reserved_db_and_service_names(self):
        for bad in ["postgres", "template0", "template1", "db-a", "x" * 64, "db name", "--clean", "a=b", "db\n"]:
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                pg.database(bad)

    def test_corrupt_or_wrong_archive_cannot_create_a_database(self):
        with TemporaryDirectory() as td:
            path = Path(td) / "data.dump"
            fake = Fake()
            checksum = pg.backup(fake, "lucidx", path)
            with self.assertRaises(FileExistsError):
                pg.backup(fake, "lucidx", path)
            for value in ("not-a-digest", "c" * 64):
                with self.assertRaises(ValueError):
                    pg.restore(fake, "restored", path, value)
            path.write_bytes(b"PGDMPdifferent")
            with self.assertRaises(ValueError):
                pg.restore(fake, "restored", path, checksum)
            self.assertEqual(1, len(fake.calls))

    def test_restore_requires_createdb_and_transaction_no_clean_no_replication_of_roles(self):
        with TemporaryDirectory() as td:
            path = Path(td) / "data.dump"
            fake = Fake()
            checksum = pg.backup(fake, "lucidx", path)
            pg.restore(fake, "restored", path, checksum)
            self.assertEqual(["pg_dump", "pg_restore", "createdb", "pg_restore"], [x[0] for x in fake.calls])
            self.assertIn("--list", fake.calls[1])
            self.assertIn("--template=template0", fake.calls[2])
            self.assertNotIn("--clean", fake.calls[3])
            for key in ("--single-transaction", "--exit-on-error", "--no-owner", "--no-privileges"):
                self.assertIn(key, fake.calls[3])
            self.assertEqual(path.read_bytes(), fake.data)

    def test_existing_database_aborts_before_restore(self):
        class Exists(Fake):
            def run(self, *args, **kwargs):
                if args[0] == "createdb":
                    raise RuntimeError("already exists")
                super().run(*args, **kwargs)

        with TemporaryDirectory() as td:
            path = Path(td) / "data.dump"
            fake = Exists()
            checksum = pg.backup(fake, "lucidx", path)
            with self.assertRaises(RuntimeError):
                pg.restore(fake, "existing", path, checksum)
            self.assertEqual(2, len(fake.calls))
