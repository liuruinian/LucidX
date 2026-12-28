import base64
import importlib.util
import json
import secrets
import unittest
from unittest.mock import patch

import yaml
from check_build_policy import DEFAULT_ROOT

CLUSTER = DEFAULT_ROOT / "lucidx-deploy/apisix-cluster"


class ApisixTest(unittest.TestCase):
    def test_optional_status_is_tls_only_and_separate_from_user_controlled_routes(self):
        path = CLUSTER / "extensions" / "status.yaml"
        route = yaml.safe_load(path.read_text(encoding="utf-8"))
        self.assertEqual("lx_ext_key_status_v1", route["id"])
        self.assertEqual("/open/lucidx/v1/status", route["uri"])
        self.assertEqual(["GET"], route["methods"])
        self.assertIn(["scheme", "==", "https"], route["vars"])
        self.assertNotIn("lucidx-managed", route.get("labels", {}))
        self.assertTrue(route["upstream"]["tls"]["verify"])
        self.assertEqual("https", route["upstream"]["scheme"])
        self.assertEqual({"lucidx-system.lucidx.svc.cluster.local:8443": 1}, route["upstream"]["nodes"])

        plugins = route["plugins"]
        self.assertTrue(plugins["hmac-auth"]["hide_credentials"])
        self.assertEqual(["hmac-sha256"], plugins["hmac-auth"]["allowed_algorithms"])
        self.assertEqual(["@request-target", "date"], plugins["hmac-auth"]["signed_headers"])
        self.assertEqual({"lucidx-managed": ["true"]}, plugins["acl"]["allow_labels"])
        headers = plugins["proxy-rewrite"]["headers"]["set"]
        self.assertEqual({"X-Lx-Edge-Token": "$ENV://LUCIDX_EDGE_TOKEN"}, headers)

    def setUp(self):
        spec = importlib.util.spec_from_file_location("inject", CLUSTER / "inject_secrets.py")
        self.inject = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(self.inject)
        self.values = {key: secrets.token_urlsafe(35) for key in self.inject.REQUIRED}

    def test_missing_weak_or_reused_values_abort_before_kubectl(self):
        for value in (None, "short", "@" * 35, self.values["GRAFANA_ADMIN_PASSWORD"]):
            with self.subTest(valueType=type(value)), patch.object(self.inject.subprocess, "run") as run:
                values = {**self.values, "APISIX_ADMIN_KEY": value}
                with self.assertRaisesRegex(ValueError, "APISIX_ADMIN_KEY|distinct"):
                    self.inject.apply(values)
                run.assert_not_called()

    def test_only_secrets_receive_values_and_argv_is_clean(self):
        with patch.object(self.inject.subprocess, "run") as run:
            run.return_value.returncode = 0
            self.inject.apply(self.values)
        args, kwargs = run.call_args
        self.assertIn("--server-side", args[0])
        self.assertNotIn(self.values["APISIX_ADMIN_KEY"], str(args))
        objects = json.loads(kwargs["input"])["items"]
        self.assertTrue(all(item["kind"] == "Secret" for item in objects))
        decoded = {
            item["metadata"]["name"]: {k: base64.b64decode(v).decode() for k, v in item["data"].items()}
            for item in objects
        }
        self.assertEqual(self.values["APISIX_ADMIN_KEY"], decoded["apisix-admin"]["admin-key"])
        self.assertEqual(self.values["GRAFANA_ADMIN_PASSWORD"], decoded["grafana-admin"]["password"])
        auth = yaml.safe_load(decoded["apisix-dashboard-conf"]["conf.yaml"])["authentication"]
        self.assertEqual(self.values["APISIX_DASHBOARD_SECRET"], auth["secret"])
        self.assertEqual(self.values["APISIX_DASHBOARD_PASSWORD"], auth["users"][0]["password"])
        api = list(yaml.safe_load_all((CLUSTER / "03-apisix.yaml").read_text(encoding="utf-8")))
        deployment = next(item for item in api if item["kind"] == "Deployment")
        env = deployment["spec"]["template"]["spec"]["containers"][0]["env"]
        key = next(item for item in env if item["name"] == "APISIX_ADMIN_KEY")
        self.assertEqual({"name": "apisix-admin", "key": "admin-key"}, key["valueFrom"]["secretKeyRef"])
        config = next(item for item in api if item["kind"] == "ConfigMap")["data"]["config.yaml"]
        self.assertIn("${{APISIX_ADMIN_KEY", config)

    def test_failed_apply_does_not_disclose_server_response(self):
        with patch.object(self.inject.subprocess, "run") as run:
            run.return_value.returncode = 1
            run.return_value.stderr = str(self.values)
            with self.assertRaises(RuntimeError) as error:
                self.inject.apply(self.values)
            self.assertTrue(all(value not in str(error.exception) for value in self.values.values()))
