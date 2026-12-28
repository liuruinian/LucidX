"""Local topology and application image invariants."""

import unittest

import yaml
from check_build_policy import DEFAULT_ROOT

BASE = DEFAULT_ROOT / "lucidx-deploy"
JAVA = {"lucidx-" + name for name in ("auth", "bff", "system", "gateway")}


class ImageTest(unittest.TestCase):
    def test_non_root_pinned_runtime_no_remote_package_install_and_small_context(self):
        for path in (BASE / "docker/Dockerfile.service", DEFAULT_ROOT / "lucidx-fe/Dockerfile"):
            body = path.read_text(encoding="utf-8")
            self.assertRegex(body, r"(?m)^FROM [a-z0-9/_.:-]+@sha256:[a-f0-9]{64}$")
            self.assertRegex(body, r"(?m)^USER [1-9]\d+:[1-9]\d+$")
            for key in ("apt-get", "apk add", "COPY . ", "ADD http"):
                self.assertNotIn(key, body)

    def test_local_isolation_no_shared_container_name_or_infra_port(self):
        cfg = yaml.safe_load((BASE / "docker-compose.dev.yaml").read_text(encoding="utf-8"))
        self.assertEqual(JAVA | {"frontend", "postgres", "nacos", "redis"}, set(cfg["services"]))
        self.assertTrue(cfg["networks"]["default"]["internal"])
        for name, item in cfg["services"].items():
            self.assertNotIn("container_name", item)
            self.assertIn("healthcheck", item)
            if name == "frontend":
                self.assertIn("127.0.0.1", str(item["ports"]))
            else:
                self.assertNotIn("ports", item)
        for name in JAVA:
            self.assertIn("NACOS_SERVER_ADDR", cfg["services"][name]["environment"])
        self.assertNotIn("DB_PASSWORD", cfg["services"]["lucidx-bff"]["environment"])

    def test_production_uses_external_dependencies_and_only_role_specific_file_secrets(self):
        cfg = yaml.safe_load((BASE / "docker-compose.saas.yaml").read_text(encoding="utf-8"))
        self.assertEqual(JAVA | {"frontend"}, set(cfg["services"]))
        for name, item in cfg["services"].items():
            self.assertNotIn("ports", item)
            self.assertNotIn("env_file", item)
            self.assertNotIn("latest", item["image"])
            self.assertIn("@sha256:", item["image"])
            self.assertTrue(item["read_only"])
            for key in ("restart", "healthcheck", "mem_limit", "cpus", "stop_grace_period", "tmpfs"):
                self.assertIn(key, item)
            for key in ("POSTGRES_PASSWORD", "DB_PASSWORD", "NACOS_PASSWORD", "REDIS_PASSWORD", "INTERNAL_API_TOKEN"):
                self.assertNotIn(key, item.get("environment", {}))
            if name in JAVA:
                self.assertIn("NACOS_PASSWORD", str(item["secrets"]))
                self.assertEqual(name == "lucidx-system", "DB_PASSWORD" in str(item["secrets"]))
            else:
                self.assertNotIn("secrets", item)

    def test_browser_entry_maps_both_prefixes_to_bff_and_does_not_log_credentials(self):
        cfg = (DEFAULT_ROOT / "lucidx-fe/nginx.conf").read_text(encoding="utf8")
        for item in (
            "location ^~ /bff/",
            "location ^~ /api/",
            "proxy_pass http://lucidx-bff:8083/bff/",
            "proxy_pass http://lucidx-bff:8083/bff/api/",
            "proxy_buffering off",
            "proxy_intercept_errors off",
            "access_log off",
            "client_max_body_size",
            "try_files",
        ):
            self.assertIn(item, cfg)
        self.assertNotIn("proxy_hide_header Set-Cookie", cfg)
        self.assertNotIn("lucidx-system:", cfg)

    def test_disposable_launch_and_cleanup_reject_user_supplied_names_and_tags(self):
        import sys

        sys.path.insert(0, str(BASE / "scripts"))
        import quickstart as qs

        for value in ("lucidx", "", "lxdev-", "../", "dev", "lxdev-12345678901a-other"):
            with self.assertRaises(ValueError):
                qs.check_project(value)
        for tag in ("-t", "a:other", "latest", "https://remote/other"):
            with self.assertRaises(ValueError):
                qs.images(tag)
        first = qs.Sandbox("local-build")
        second = qs.Sandbox("local-build")
        self.assertNotEqual(first.project, second.project)
        self.assertNotEqual(first.env["LX_LOCAL_INTERNAL"], second.env["LX_LOCAL_INTERNAL"])
        self.assertEqual(
            "redis", yaml.safe_load(qs.local_config()["shared-redis.yaml"])["spring"]["data"]["redis"]["host"]
        )
        self.assertNotIn("LX_DEV_ADMIN_PASSWORD", first.env)
        self.assertNotIn("DOCKER_HOST", first.env)
