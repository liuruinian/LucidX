"""Release checks must fail closed on an incorrect revision, a damaged package or incomplete approval."""

import io
import json
import sys
import tarfile
import unittest
import zipfile
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/release"))
import bundle
import supply


class ReleaseTests(unittest.TestCase):
    def test_source_excludes_runtime_paths_credentials_symlinks_and_path_traversal(self):
        with TemporaryDirectory() as temp:
            folder = Path(temp)
            for path in (
                "a/../b",
                "x/.env",
                "logs/auth.log",
                "dir/private.jwks",
                "target/ship.jar",
                "x/node_modules/package.json",
                "/etc/hosts",
                r"x\file",
                "x/a.dump",
                "x/secrets.pem",
            ):
                with self.subTest(path=path), self.assertRaises(ValueError):
                    bundle.safe_name(path)
            bundle.safe_name("lucidx-deploy/env.example")
            bundle.safe_name("lucidx-deploy/docker/dev.env")
            (folder / "data").write_bytes(b"safe")
            with self.assertRaises(ValueError):
                bundle.read_source(folder, "../data")

    def test_delivery_requires_complete_unique_matching_checksums(self):
        with TemporaryDirectory() as temp:
            path = Path(temp)
            item = path / "release.json"
            item.write_bytes(b"release")
            bundle.write_sums(path)
            bundle.verify_sums(path)
            item.write_bytes(b"altered")
            with self.assertRaises(ValueError):
                bundle.verify_sums(path)
            item.write_bytes(b"release")
            extra = path / "extra"
            extra.write_text("unexpected", encoding="utf-8")
            with self.assertRaises(ValueError):
                bundle.verify_sums(path)
            sums = path / "SHA256SUMS"
            sums.write_text((sha256(b"release").hexdigest() + "  ../release.json\n"), encoding="utf-8")
            with self.assertRaises(ValueError):
                bundle.verify_sums(path)

    def test_source_proof_matches_the_archive_and_refuses_transitively_changed_payloads(self):
        with TemporaryDirectory() as temp:
            path = Path(temp)
            source = path / "source.zip"
            inventory = {"LICENSE": sha256(b"text").hexdigest()}
            bundle.write_json(path / "sources.json", inventory)

            def prepare(entries):
                with zipfile.ZipFile(source, "w") as output:
                    for key, value in entries.items():
                        output.writestr(key, value)
                return {"sourceSha256": bundle.sha(source), "inventorySha256": bundle.sha(path / "sources.json")}

            valid = prepare({"LICENSE": "text"})
            bundle.verify_source(path, valid)
            for payload in ({"LICENSE": "different"}, {"LICENSE": "text", "extra.md": ""}, {"../x": "text"}, {}):
                proof = prepare(payload)
                with self.assertRaises(ValueError):
                    bundle.verify_source(path, proof)
                with self.assertRaises(ValueError):
                    bundle.verify_source(path, valid)

    def test_license_and_vulnerability_reports_do_not_imply_legal_approval(self):
        for license_id in ("", "NOASSERTION", "GPL-3.0-only", "AGPL-3.0-only", "LicenseRef-Commercial"):
            self.assertTrue(supply.needs_review(license_id))
        self.assertFalse(supply.needs_review("Apache-2.0"))
        self.assertFalse(supply.needs_review("MIT"))
        self.assertTrue(supply.needs_review("MIT OR GPL-3.0-only"))

    def test_scanners_reject_empty_evidence_and_secrets_even_without_high_cve(self):
        for data in ({}, {"matches": []}, {"Results": []}):
            with self.assertRaises(ValueError):
                supply.validate_scans(data, data)
        grype = {"matches": [], "descriptor": {"name": "grype", "version": "1", "db": {"built": "now"}}}
        trivy = {"SchemaVersion": 2, "Results": [{"Target": "app", "Secrets": [{"RuleID": "example"}]}]}
        with self.assertRaises(ValueError):
            supply.validate_scans(grype, trivy)
        trivy["Results"][0].pop("Secrets")
        supply.validate_scans(grype, trivy)
        grype["matches"].append({"vulnerability": {"severity": "High", "id": "fixture"}})
        with self.assertRaises(ValueError):
            supply.validate_scans(grype, trivy)

    def test_snapshot_or_local_build_is_never_promotable(self):
        for value in ("0.1.0-SNAPSHOT", "latest", "0.1.0-local.2", "0.1.0-rc", "../test", "01.1.0"):
            with self.assertRaises(ValueError):
                bundle.version(value, commercial=True)
        self.assertEqual("1.0.0", bundle.version("1.0.0", commercial=True))
        self.assertEqual("0.1.0-rc.2", bundle.version("0.1.0-rc.2", commercial=True))

    def test_archive_manifest_config_and_layers_must_match_the_scanned_image(self):
        with TemporaryDirectory() as temp:
            data = {}

            def blob(value):
                raw = json.dumps(value).encode("ascii")
                digest = sha256(raw).hexdigest()
                data["blobs/sha256/" + digest] = raw
                return {"size": len(raw), "digest": "sha256:" + digest}

            config = blob(
                {
                    "architecture": "amd64",
                    "os": "linux",
                    "config": {"Labels": {"org.opencontainers.image.revision": "local-test"}},
                }
            )
            layer = blob({"app": "fixture"})
            manifest = blob({"config": config, "layers": [layer]})
            data["index.json"] = json.dumps({"manifests": [manifest]}).encode("ascii")
            path = Path(temp) / "fixture.tar"

            def write():
                with tarfile.open(path, "w") as archive:
                    for name, value in data.items():
                        item = tarfile.TarInfo(name)
                        item.size = len(value)
                        archive.addfile(item, io.BytesIO(value))

            write()
            self.assertEqual(manifest["digest"], supply.verify_oci(path, config["digest"], "local-test"))
            for digest, revision in [(layer["digest"], "local-test"), (config["digest"], "wrong")]:
                with self.assertRaises(ValueError):
                    supply.verify_oci(path, digest, revision)
            data["blobs/sha256/" + layer["digest"][7:]] = b"X" * layer["size"]
            write()
            with self.assertRaises(ValueError):
                supply.verify_oci(path, config["digest"], "local-test")

    def test_delivered_application_bytes_must_be_the_same_as_the_tested_build(self):
        data = b"tested artifact"
        buffer = io.BytesIO()
        with tarfile.open(fileobj=buffer, mode="w") as layer:
            member = tarfile.TarInfo("opt/lucidx/app.jar")
            member.size = len(data)
            layer.addfile(member, io.BytesIO(data))
        valid = {"opt/lucidx/app.jar": sha256(data).hexdigest()}
        supply.verify_payload([io.BytesIO(buffer.getvalue())], valid)
        for bad in ({"opt/lucidx/app.jar": "e" * 64}, {**valid, "missing": "d" * 64}, {}):
            with self.assertRaises(ValueError):
                supply.verify_payload([io.BytesIO(buffer.getvalue())], bad)

    def test_missing_development_dependencies_or_java_layers_are_rejected(self):
        with self.assertRaises(ValueError):
            supply.require_catalog("frontend-lock", [{"name": "axios", "type": "npm"}], [{"Type": "npm"}])
        with self.assertRaises(ValueError):
            supply.require_catalog("lucidx-gateway", [{"type": "apk"}], [{"Type": "alpine"}])
        with self.assertRaises(ValueError):
            supply.require_catalog("frontend", [], [{"Type": "alpine"}])


if __name__ == "__main__":
    unittest.main()
