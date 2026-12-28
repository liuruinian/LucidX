import contextlib
import io
import json
import subprocess
import tempfile
import unittest
from pathlib import Path

import check_secrets as scan


class SecretPolicyTest(unittest.TestCase):
    def test_workflows_accept_direct_secret_references_without_literals_or_fallbacks(self):
        workflow = Path(".github/workflows/delivery.yml")
        prefix = "LX_PROBE_PASSWORD" + ": "
        ref = "${{ secrets.LX_PROBE_PASSWORD }}"
        self.assertEqual([], scan.findings(workflow, "  " + prefix + ref))
        self.assertEqual([], scan.findings(workflow, "GH_TOKEN" + ": ${{ github.token }}"))
        for value in (
            ref + "suffix",
            "prefix" + ref,
            ref.replace(" }}", " || 'fallback' }}"),
            "${{ vars.CREDENTIAL }}",
            "${{ inputs.VALUE }}",
            "${{ 'plain' }}",
            "sample",
            ref + " # extra",
        ):
            with self.subTest(value=value):
                self.assertTrue(scan.findings(workflow, prefix + value))
        for path in ("actions.yml", ".github/workflows/nested/other.yml", ".github/workflows/config.env"):
            self.assertTrue(scan.findings(Path(path), prefix + ref))

    def test_apisix_environment_reference_requires_only_an_environment_variable_name(self):
        prefix = "X-Lx-Edge-Token: "
        path = Path("route.yaml")
        self.assertEqual([], scan.findings(path, prefix + '"$ENV://LUCIDX_EDGE_TOKEN"'))
        for value in ("$ENV://", "$ENV://A:value", "token", "$ENV://A?fallback", "$ENV://TOKEN/path"):
            self.assertTrue(scan.findings(path, prefix + value))

    def test_flowable_schema_metadata_is_not_an_endpoint_but_real_addresses_still_fail(self):
        migration = Path("lucidx-deploy/sql/migration/workflow/V110000_1__flowable_8_postgresql.sql")
        release = "8." + "0.0.0"
        line = f"values ('schema.version', '{release}', 1);"

        self.assertEqual([], scan.findings(migration, line))
        self.assertEqual([], scan.findings(migration, f"values ('schema.history', 'create({release})', 1);"))
        self.assertTrue(scan.findings(migration, line + " -- host=" + release))
        self.assertTrue(scan.findings(migration, line.replace("schema.version", "host")))
        self.assertTrue(scan.findings(migration, line.replace(release, "10." + "20.30.40")))
        self.assertTrue(scan.findings(Path("application.yml"), line))

    def test_sensitive_assignments_dsn_tokens_and_key_material_are_blocked(self):
        value = "not" + "For" + "Checkin29!"
        for line in [
            *(key + "=" + value for key in ("DB_PASSWORD", "mail.smtp.username", "ADMIN_API_KEY", "ACCESS_TOKEN")),
            *(key + ": " + value for key in ("smtp.password", "secret")),
            *("password" + op + '"' + value + '"' for op in (" = ", ": ")),
            "Authorization: Bearer " + value,
            "<pass" + "word>" + value + "</password>",
            "pass" + "word: ${APP_PASS:-" + value + "}",
            "  - --requirepass " + value,
            "jdbc:postgresql://demo:" + value + "@localhost/app",
            "https://localhost/?acc" + "ess_token=" + value,
            "-----BEGIN " + "RSA PRIVATE KEY-----",
            json.dumps(dict(kty="RSA", kid="new", d=value)),
            "ghp_" + "Z" * 36,
            "eyJ" + "Q" * 14 + "." + "B" * 24 + "." + "C" * 20,
        ]:
            with self.subTest(line=line):
                self.assertTrue(scan.findings(Path("config.yml"), line))

    def test_public_and_loopback_values_are_allowed_only_in_safe_contexts(self):
        for line in [
            "password: ${DB_PASSWORD:}",
            "secret: ${VALUE:?required}",
            "https://console.example.org/",
            "localhost:5432",
            "http://127.0.0.1:8080",
            "https://docs.spring.io/spring-security/",
            "access-token-ttl: PT4M",
            "return secret == null;",
            "BFF_AUTH_CLIENT_SECRET=",
        ]:
            self.assertEqual([], scan.findings(Path("app.yml"), line), line)
        for line in [
            "DB_HOST=" + "private.db." + "corp.net",
            "smtp.host=" + "smtp." + "corp.net",
            "NACOS_SERVER_ADDR=" + "10." + "20.30.40:8848",
            "jdbc:postgresql://" + "example-tenant" + ".rds." + "amazonaws.com/app",
            "https://prod." + "internal." + "corp.net",
            "remote: https://[" + "2001:" + "db9::1]:9443",
        ]:
            self.assertTrue(scan.findings(Path("deploy.yml"), line), line)

    def test_report_never_prints_values_and_scans_git_index_even_if_worktree_is_edited(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            subprocess.run(["git", "init", "-q"], cwd=root, check=True)
            candidate = root / "demo.env"
            sample = "syntheticCredentialForCI!"
            assignment = "SMTP_PASSWORD" + "="
            candidate.write_text(assignment + sample, encoding="utf-8")
            subprocess.run(["git", "add", "demo.env"], cwd=root, check=True)
            candidate.write_text(assignment, encoding="utf-8")
            output = io.StringIO()
            with contextlib.redirect_stdout(output):
                self.assertEqual(1, scan.check(root, staged=True))
                self.assertEqual(0, scan.check(root, staged=False))
            self.assertIn("demo.env:1", output.getvalue())
            self.assertNotIn(sample, output.getvalue())

    def test_forbidden_paths_and_multiline_private_jwk(self):
        for name in [".env", ".env.cloud", "signing.p12", "keys.pem", "prod.jwk", "key.keystore"]:
            self.assertTrue(scan.findings(Path(name), ""))
        self.assertTrue(
            scan.findings(Path("auth.json"), json.dumps({"keys": [{"kty": "RSA", "d": str("z" * 256)}]}, indent=2))
        )


if __name__ == "__main__":
    unittest.main()
