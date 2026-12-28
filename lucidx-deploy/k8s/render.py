"""Render role-scoped Kubernetes objects from an approved site and immutable image manifest."""

import argparse
import ipaddress
import json
import re
import sys
from copy import deepcopy
from pathlib import Path

import yaml

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "scripts"))
import cloud  # noqa: E402

WEB, AUTH, SYSTEM, GATEWAY, BFF, STOCK = (
    "frontend",
    "lucidx-auth",
    "lucidx-system",
    "lucidx-gateway",
    "lucidx-bff",
    "lucidx-stock",
)
PORTS = {WEB: 8088, AUTH: 8081, SYSTEM: 8082, GATEWAY: 8080, BFF: 8083, STOCK: 8090}
NAME = "app.kubernetes.io/name"
TRACK = "lucidx.io/track"
NS = "kubernetes.io/metadata.name"
MAX_REPLICAS = 3
# Application ports only. kubelet health checks originate from the node.
PEERS = {
    WEB: (BFF,),
    AUTH: (SYSTEM,),
    SYSTEM: (AUTH,),
    GATEWAY: (BFF, AUTH, SYSTEM, STOCK),
    BFF: (AUTH, GATEWAY, SYSTEM),
    STOCK: (AUTH, SYSTEM),
}
EXTERNAL = {
    WEB: (),
    AUTH: ("nacos", "redis"),
    GATEWAY: ("nacos", "redis", "issuer"),
    BFF: ("nacos", "redis", "issuer"),
    SYSTEM: ("nacos", "postgres", "apisix", "issuer"),
    STOCK: ("nacos", "postgres", "issuer"),
}


def check(site, images):
    keys = {"namespace", "edgeNamespace", "configRevision", "secretRevision", "external", "database"}
    if set(site) != keys or set(images) not in (set(cloud.ROLES), set(PORTS)):
        raise ValueError("Use the reviewed site schema and all five roles. Only lucidx-stock is optional.")
    for key in keys - {"external", "database"}:
        value = site[key]
        if (
            not isinstance(value, str)
            or not re.fullmatch(r"[a-z][a-z0-9-]{0,38}[a-z0-9]", value)
            or value in ("default", "kube-system", "kube-public", "kube-node-lease")
        ):
            raise ValueError("Expected a dedicated namespace or an immutable configuration revision")
    if site["namespace"] == site["edgeNamespace"]:
        raise ValueError("Separate the edge controller and application namespaces")
    for value in images.values():
        cloud.image(value)
    if set(site["external"]) != set().union(*EXTERNAL.values()):
        raise ValueError("Missing or unexpected external endpoint")
    for endpoint in site["external"].values():
        if set(endpoint) != {"addresses", "ports"} or not endpoint["addresses"] or not endpoint["ports"]:
            raise ValueError("Supply destination networks and ports")
        for cidr in endpoint["addresses"]:
            net = ipaddress.ip_network(cidr)
            if (
                net.prefixlen != net.max_prefixlen
                or net.is_loopback
                or net.is_multicast
                or net.is_unspecified
                or net.is_link_local
            ):
                raise ValueError("Pin specific routed addresses for external dependencies")
        if not all(type(port) is int and 1 <= port <= 65535 for port in endpoint["ports"]):
            raise ValueError("Invalid TCP port")


def budgets(site, images):
    limits = site["database"]
    if set(limits) != {"ordinaryLimit", "otherConnections"} or any(
        type(n) is not int or n < 0 for n in limits.values()
    ):
        raise ValueError("Specify integer connection quotas")
    # One surge, one canary and at most one terminating generation. Serialize successive rollouts.
    extra = MAX_REPLICAS + 2
    pools = {SYSTEM: 7, STOCK: 3} if STOCK in images else {SYSTEM: 10}
    cost = {role: size * (MAX_REPLICAS + extra) for role, size in pools.items()}
    total = sum(cost.values()) + limits["otherConnections"]
    if total > limits["ordinaryLimit"]:
        raise ValueError(f"Rollout requires {total} ordinary PostgreSQL connections")
    return {
        role: {
            "DB_POOL_MAX": str(size),
            "DB_MAX_REPLICAS": str(MAX_REPLICAS),
            "DB_EXTRA_REPLICAS": str(extra),
            "DB_OTHER_CONNECTIONS": str(total - cost[role]),
        }
        for role, size in pools.items()
    }


def selection(role, *, stable=False):
    return {"matchLabels": {NAME: role, **({TRACK: "stable"} if stable else {})}}


def network(role, site, images):
    def namespace(name):
        return {"namespaceSelector": {"matchLabels": {NS: name}}}

    def rule(direction, target, ports):
        return {direction: target, "ports": [{"protocol": "TCP", "port": p} for p in ports]}

    incoming = [{"podSelector": selection(source)} for source in images if role in PEERS[source]]
    if role in (WEB, GATEWAY):
        incoming.append({**namespace(site["edgeNamespace"]), "podSelector": {"matchLabels": {"app": "apisix"}}})
    dns = {**namespace("kube-system"), "podSelector": {"matchLabels": {"k8s-app": "kube-dns"}}}
    outgoing = [{"to": [dns], "ports": [{"protocol": proto, "port": 53} for proto in ("UDP", "TCP")]}]
    for target in PEERS[role]:
        if target in images:
            outgoing.append(rule("to", [{"podSelector": selection(target)}], [PORTS[target]]))
    for key in EXTERNAL[role]:
        target = site["external"][key]
        peers = [{"ipBlock": {"cidr": ip}} for ip in target["addresses"]]
        outgoing.append(rule("to", peers, target["ports"]))
    return {
        "podSelector": selection(role),
        "policyTypes": ["Ingress", "Egress"],
        "ingress": [rule("from", incoming, [PORTS[role]])],
        "egress": outgoing,
    }


def role_data(role):
    item = deepcopy(cloud.TEMPLATE["services"][SYSTEM if role == STOCK else role])
    if role == STOCK:
        item["environment"] = {
            k: v for k, v in item["environment"].items() if not k.startswith(("APISIX_", "LUCIDX_APIKEY_"))
        }
        item["environment"].update(SERVICE_PORT=PORTS[role], SERVER_PORT=PORTS[role], BUSINESS_ENABLED="true")
        item["secrets"] = ["NACOS_PASSWORD", "DB_PASSWORD", "INTERNAL_API_TOKEN"]
    return item


def environment(role, site, db):
    values = role_data(role).get("environment", {})
    values.update(db.get(role, {}))
    if role == STOCK:
        values["DB_NAME"] = "${STOCK_DB_NAME:?required}"
        values["DB_USERNAME"] = "${STOCK_DB_USERNAME:?required}"
    result = []
    for key, value in sorted(values.items()):
        ref = re.fullmatch(r"\$\{([A-Z0-9_]+):\?required}", str(value))
        if ref:
            config = {"key": ref[1], "name": "lucidx-site-" + site["configRevision"]}
            result.append({"name": key, "valueFrom": {"configMapKeyRef": config}})
        elif "$" in str(value):
            raise ValueError(f"Unrecognized configuration reference for {key}")
        else:
            result.append({"name": key, "value": str(value)})
    return result


def pod(role, site, image, db):
    frontend = role == WEB
    uid = 101 if frontend else 10001
    size = "32Mi" if frontend else "256Mi"
    mounts = [{"name": "tmp", "mountPath": "/tmp"}]
    volumes = [{"name": "tmp", "emptyDir": {"medium": "Memory", "sizeLimit": size}}]
    if not frontend:
        name = role + "-" + site["secretRevision"]
        keys = role_data(role)["secrets"]
        volumes.append(
            {
                "name": "credentials",
                "secret": {
                    "secretName": name,
                    "defaultMode": 0o440,
                    "items": [{"key": key, "path": key} for key in keys],
                },
            }
        )
        mounts.append({"name": "credentials", "mountPath": "/run/secrets", "readOnly": True})
        if role == AUTH:
            volumes.append(
                {
                    "name": "signer",
                    "secret": {
                        "secretName": "lucidx-signer-" + site["secretRevision"],
                        "defaultMode": 0o440,
                        "items": [{"key": "lucidx-auth.jwks", "path": "lucidx-auth.jwks"}],
                    },
                }
            )
            mounts.append({"name": "signer", "mountPath": "/run/auth", "readOnly": True})

    def probe(kind, seconds, failures):
        path = "/healthz" if frontend else "/actuator/health/" + kind
        return {
            "httpGet": {"path": path, "port": "http"},
            "periodSeconds": seconds,
            "timeoutSeconds": 3,
            "failureThreshold": failures,
        }

    resources = {
        "requests": {"cpu": "50m" if frontend else "350m", "memory": "32Mi" if frontend else "512Mi"},
        "limits": {"cpu": "1" if frontend else "2", "memory": "128Mi" if frontend else "1Gi"},
    }
    container = {
        "name": role,
        "image": image,
        "imagePullPolicy": "IfNotPresent",
        "ports": [{"name": "http", "containerPort": PORTS[role]}],
        "securityContext": {
            "readOnlyRootFilesystem": True,
            "allowPrivilegeEscalation": False,
            "capabilities": {"drop": ["ALL"]},
        },
        "resources": resources,
        "volumeMounts": mounts,
        "env": environment(role, site, db),
        "startupProbe": probe("liveness", 5, 48),
        "readinessProbe": probe("readiness", 4, 2),
        "livenessProbe": probe("liveness", 10, 4),
        "lifecycle": {"preStop": {"sleep": {"seconds": 8}}},
    }
    return {
        "automountServiceAccountToken": False,
        "enableServiceLinks": False,
        "terminationGracePeriodSeconds": 70,
        "nodeSelector": {"kubernetes.io/os": "linux", "kubernetes.io/arch": "amd64"},
        "securityContext": {
            "runAsNonRoot": True,
            "runAsUser": uid,
            "runAsGroup": uid,
            "fsGroup": uid,
            "seccompProfile": {"type": "RuntimeDefault"},
        },
        "topologySpreadConstraints": [
            {
                "maxSkew": 1,
                "topologyKey": "kubernetes.io/hostname",
                "nodeAffinityPolicy": "Honor",
                "nodeTaintsPolicy": "Honor",
                "whenUnsatisfiable": "DoNotSchedule",
                "labelSelector": selection(role),
            }
        ],
        "volumes": volumes,
        "containers": [container],
    }


def render(site, images):
    check(site, images)
    db = budgets(site, images)
    items = []
    for role in sorted(images):
        stable = selection(role, stable=True)
        labels = stable["matchLabels"]

        def resource(api, kind, spec):
            meta = {"namespace": site["namespace"], "name": role, "labels": {NAME: role}}
            items.append({"apiVersion": api, "kind": kind, "metadata": meta, "spec": spec})

        resource("networking.k8s.io/v1", "NetworkPolicy", network(role, site, images))
        resource(
            "v1",
            "Service",
            {
                "type": "ClusterIP",
                "selector": labels,
                "ports": [{"name": "http", "port": PORTS[role], "targetPort": "http"}],
            },
        )
        resource("policy/v1", "PodDisruptionBudget", {"maxUnavailable": 1, "selector": stable})
        resource(
            "apps/v1",
            "Deployment",
            {
                "selector": stable,
                "minReadySeconds": 10,
                "revisionHistoryLimit": 4,
                "progressDeadlineSeconds": 480,
                "strategy": {"type": "RollingUpdate", "rollingUpdate": {"maxSurge": 1, "maxUnavailable": 0}},
                "template": {"metadata": {"labels": labels}, "spec": pod(role, site, images[role], db)},
            },
        )
        resource(
            "autoscaling/v2",
            "HorizontalPodAutoscaler",
            {
                "minReplicas": 2,
                "maxReplicas": MAX_REPLICAS,
                "scaleTargetRef": {"apiVersion": "apps/v1", "kind": "Deployment", "name": role},
                "metrics": [
                    {
                        "type": "Resource",
                        "resource": {"name": "cpu", "target": {"type": "Utilization", "averageUtilization": 70}},
                    }
                ],
                "behavior": {
                    "scaleDown": {"stabilizationWindowSeconds": 300},
                    "scaleUp": {"policies": [{"type": "Pods", "value": 1, "periodSeconds": 60}]},
                },
            },
        )
    return items


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--site", required=True, type=Path)
    parser.add_argument("--images", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    docs = render(yaml.safe_load(args.site.read_text(encoding="utf-8")), json.loads(args.images.read_text("utf-8")))
    with args.output.open("x", encoding="utf-8", newline="\n") as handle:
        yaml.safe_dump_all(docs, handle, sort_keys=False, explicit_start=True)


if __name__ == "__main__":
    main()
