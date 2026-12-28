import unittest

import yaml
from check_baseline import DEFAULT_ROOT

DEPLOY = DEFAULT_ROOT / "lucidx-deploy"


class DeploymentSecurityTest(unittest.TestCase):
    def test_every_routed_service_has_rate_burst_and_concurrency(self):
        config = yaml.safe_load((DEPLOY / "nacos/config/lucidx-gateway.yaml").read_text(encoding="utf-8"))
        routes = config["spring"]["cloud"]["gateway"]["server"]["webflux"]["routes"]
        self.assertTrue({"lucidx-auth", "lucidx-system", "lucidx-bff"}.issubset({item["id"] for item in routes}))
        self.assertEqual(len(routes), len({item["id"] for item in routes}))
        for route in routes:
            self.assertNotIn("/internal", str(route["predicates"]))
            for key in ("lx-rate", "lx-burst", "lx-concurrency"):
                value = route["metadata"][key]
                self.assertTrue(type(value) is int and 0 < value <= 1_000_000)

    def test_nacos_grpc_transport_does_not_trigger_an_unused_gateway_transcoder(self):
        config = DEFAULT_ROOT / "lucidx-services/lucidx-gateway/src/main/resources/application.yaml"
        webflux = yaml.safe_load(config.read_text(encoding="utf-8"))["spring"]["cloud"]["gateway"]["server"]["webflux"]
        self.assertIs(False, webflux.get("filter", {}).get("json-to-grpc", {}).get("enabled"))
        routes = (DEPLOY / "nacos/config/lucidx-gateway.yaml").read_text(encoding="utf-8")
        self.assertNotIn("JsonToGrpc", routes)

    def test_signer_file_is_read_only_and_never_shared_with_other_services(self):
        compose = yaml.safe_load((DEPLOY / "docker-compose.saas.yaml").read_text(encoding="utf-8"))
        for name, service in compose["services"].items():
            if name == "frontend":
                self.assertNotIn("secrets", service)
                self.assertNotIn("AUTH_JWK", str(service))
                continue
            self.assertIn(service["environment"]["SPRING_PROFILES_ACTIVE"], ("cloud", "prod", "production"))
            if name == "lucidx-auth":
                mount = next(v for v in service["volumes"] if v["target"] == service["environment"]["AUTH_JWK_FILE"])
                self.assertIs(mount["read_only"], True)
                self.assertIs(mount["bind"]["create_host_path"], False)
                self.assertIn("AUTH_JWK_HOST_FILE:?", mount["source"])
            else:
                for private in ("AUTH_JWK_HOST_FILE", "AUTH_JWK_FILE", "lucidx-auth.jwks", "AUTH_ACTIVE_KID"):
                    self.assertNotIn(private, str(service))

    def test_profile_templates_declare_required_client_secrets_and_disable_password(self):
        for path in ["cloud.env.example", "env.example"]:
            settings = dict(
                line.split("=", 1)
                for line in (DEPLOY / path).read_text(encoding="utf-8").splitlines()
                if line and not line.startswith("#")
            )
            for key in [
                "AUTH_SERVICE_CLIENT_SECRET",
                "AUTH_WEB_CLIENT_SECRET",
                "BFF_AUTH_CLIENT_SECRET",
                "APISIX_ADMIN_KEY",
                "INTERNAL_API_TOKEN",
                "LUCIDX_APIKEY_MASTER_KEY",
            ]:
                self.assertEqual("", settings[key])
            self.assertEqual("false", settings["AUTH_PASSWORD_GRANT_ENABLED"])
            self.assertNotIn("password", settings["AUTH_WEB_GRANT_TYPES"])


if __name__ == "__main__":
    unittest.main()
