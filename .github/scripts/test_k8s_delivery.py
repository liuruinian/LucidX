"""Render the real deployment inputs, including the separate optional generated service."""

import sys
import unittest
from copy import deepcopy

import yaml
from check_build_policy import DEFAULT_ROOT

HERE = DEFAULT_ROOT / "lucidx-deploy/k8s"
sys.path.insert(0, str(HERE))
import render  # noqa: E402


class KubernetesTest(unittest.TestCase):
    def test_disposable_cluster_uses_loopback_and_no_environment_networks(self):
        item = yaml.safe_load((HERE / "kind-cluster.yaml").read_text(encoding="utf-8"))
        self.assertEqual({"apiServerAddress": "127.0.0.1"}, item["networking"])
        self.assertEqual(2, sum(n["role"] == "worker" for n in item["nodes"]))

    def setUp(self):
        self.site = yaml.safe_load((HERE / "site.example.yaml").read_text(encoding="utf-8"))
        self.roles = {"lucidx-" + x for x in ("system", "auth", "bff", "gateway")} | {"frontend"}
        self.images = {role: "registry.example.invalid/" + role + "@sha256:" + "e" * 64 for role in self.roles}

    def test_service_health_spread_disruption_and_rollout(self):
        for optional in (False, True):
            roles = set(self.roles)
            if optional:
                roles.add("lucidx-stock")
                self.images["lucidx-stock"] = "registry.example.invalid/stock@sha256:" + "b" * 64
            resources = render.render(self.site, self.images)
            self.assertEqual(len(roles) * 5, len(resources))
            for name in roles:
                items = {r["kind"]: r["spec"] for r in resources if r["metadata"]["name"] == name}
                self.assertEqual("ClusterIP", items["Service"]["type"])
                self.assertEqual(1, items["PodDisruptionBudget"]["maxUnavailable"])
                self.assertEqual(2, items["HorizontalPodAutoscaler"]["minReplicas"])
                deployment = items["Deployment"]
                self.assertEqual({"maxSurge": 1, "maxUnavailable": 0}, deployment["strategy"]["rollingUpdate"])
                pod = deployment["template"]["spec"]
                (spread,) = pod["topologySpreadConstraints"]
                self.assertEqual("Honor", spread.get("nodeTaintsPolicy"))
                self.assertEqual("Honor", spread.get("nodeAffinityPolicy"))
                self.assertFalse(pod["automountServiceAccountToken"])
                container = pod["containers"][0]
                self.assertEqual(self.images[name], container["image"])
                self.assertTrue(container["securityContext"]["readOnlyRootFilesystem"])
                self.assertFalse(container["securityContext"]["allowPrivilegeEscalation"])
                for key in ("startupProbe", "livenessProbe", "readinessProbe", "lifecycle"):
                    self.assertIn(key, container)
                for key in ("limits", "requests"):
                    self.assertEqual({"cpu", "memory"}, set(container["resources"][key]))
                self.assertEqual({"Egress", "Ingress"}, set(items["NetworkPolicy"]["policyTypes"]))
                if name in ("frontend", "lucidx-gateway"):
                    edge = next(
                        rule for rule in items["NetworkPolicy"]["ingress"][0]["from"] if "namespaceSelector" in rule
                    )
                    self.assertEqual({"app": "apisix"}, edge["podSelector"]["matchLabels"])
                if name != "frontend":
                    env = {x["name"]: x.get("value") for x in container["env"]}
                    self.assertEqual("false", env.get("SPRING_CLOUD_LOADBALANCER_CACHE_ENABLED"))
                if name != "lucidx-auth":
                    self.assertNotIn("lucidx-auth.jwks", str(pod))
                if name not in ("lucidx-system", "lucidx-stock"):
                    self.assertNotIn("DB_PASSWORD", str(pod))
                if name == "frontend":
                    self.assertNotIn("secret", str(pod))

    def test_budget_is_shared_across_services_and_reserves_terminating_pods_and_canary(self):
        self.images["lucidx-stock"] = "registry.example.invalid/stock@sha256:" + "b" * 64
        costs = []
        for obj in render.render(self.site, self.images):
            name = obj["metadata"]["name"]
            if obj["kind"] != "Deployment" or name not in ("lucidx-system", "lucidx-stock"):
                continue
            env = obj["spec"]["template"]["spec"]["containers"][0]["env"]
            db = {k["name"]: int(k["value"]) for k in env if "value" in k and k["name"].startswith("DB_")}
            self.assertGreaterEqual(db["DB_EXTRA_REPLICAS"], db["DB_MAX_REPLICAS"] + 2)
            total = db["DB_POOL_MAX"] * (db["DB_MAX_REPLICAS"] + db["DB_EXTRA_REPLICAS"])
            costs.append(total)
            self.assertLessEqual(total + db["DB_OTHER_CONNECTIONS"], 97)
        self.assertEqual(2, len(costs))
        self.assertLessEqual(sum(costs) + 10, 97)
        for bad in (89, 0, True):
            site = deepcopy(self.site)
            site["database"]["ordinaryLimit"] = bad
            with self.assertRaises(ValueError):
                render.render(site, self.images)

    def test_no_tags_open_world_literal_secrets_unknown_or_missing_roles(self):
        for change in ("tag", "cidr", "secret", "extra", "missing", "port", "unscoped"):
            site, images = deepcopy(self.site), dict(self.images)
            if change == "tag":
                images["frontend"] = "org/app:latest"
            if change == "cidr":
                site["external"]["postgres"]["addresses"] = ["0.0.0.0/0"]
            if change == "secret":
                site["DB_PASSWORD"] = "fixture"
            if change == "extra":
                images["wrong"] = images["frontend"]
            if change == "missing":
                del images["lucidx-auth"]
            if change == "port":
                site["external"]["nacos"]["ports"] = []
            if change == "unscoped":
                site["namespace"] = "default"
            with self.subTest(change=change), self.assertRaises(ValueError):
                render.render(site, images)
