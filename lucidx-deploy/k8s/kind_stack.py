"""Prepare local-only dependencies for a disposable cluster. No production credentials or registry pushes."""

import base64
import json
import re
import secrets
import subprocess
from contextlib import contextmanager
from pathlib import Path
from tempfile import TemporaryDirectory

import ops_nacos
import quickstart as qs
import render
import yaml
from kind_support import HERE, owned, require, run
from verify_production import key_contract


def tokens(box):
    local = box.env
    return {
        "DB_PASSWORD": local["LX_LOCAL_DB"],
        "NACOS_PASSWORD": local["LX_LOCAL_NACOS"],
        "REDIS_PASSWORD": local["LX_LOCAL_REDIS"],
        "LUCIDX_APIKEY_MASTER_KEY": local["LX_LOCAL_MASTER"],
        "INTERNAL_API_TOKEN": local["LX_LOCAL_INTERNAL"],
        "AUTH_WEB_CLIENT_SECRET": local["LX_LOCAL_WEB"],
        "BFF_AUTH_CLIENT_SECRET": local["LX_LOCAL_BFF"],
        "AUTH_SERVICE_CLIENT_SECRET": local["LX_LOCAL_SERVICE"],
        "APISIX_ADMIN_KEY": secrets.token_hex(32),
    }


def local_images(cluster, tag, *, stock=False, system_only=False):
    tags = [qs.images(tag)["LX_SYSTEM_IMAGE"]] if system_only else list(qs.images(tag).values())
    if stock:
        tags.append("lucidx/lucidx-stock:" + tag)
    mapping = {}
    for node in sorted(cluster.nodes):
        if node.endswith("-control-plane"):
            continue

        def ctr(*args):
            return run("docker", "exec", node, "ctr", "-n", "k8s.io", "images", *args)

        refs = {x.split()[0]: x.split()[2] for x in ctr("list").splitlines()[1:]}
        for tag_name in tags:
            name = tag_name.split("/")[-1].split(":")[0]
            ref = "docker.io/" + tag_name
            digest = refs.get(ref, "")
            require(re.fullmatch(r"sha256:[a-f0-9]{64}", digest), "Missing local OCI manifest for " + name)
            immutable = ref.rsplit(":", 1)[0] + "@" + digest
            if immutable not in refs:
                ctr("tag", ref, immutable)
            status = json.loads(run("docker", "exec", node, "crictl", "inspecti", immutable))["status"]
            require(
                status["id"] == run("docker", "image", "inspect", "--format", "{{.Id}}", tag_name),
                "Node image does not match the built local image",
            )
            require(mapping.setdefault(name, immutable) == immutable, "Image digests disagree across worker nodes")
    return mapping


def attach(cluster, box):
    network = cluster.name + "-local"
    owned(cluster.name, network)
    net = json.loads(run("docker", "network", "inspect", network))[0]
    require(net["Internal"], "Local databases require an internal network")
    services = {k: box.cid(k) for k in qs.INFRA}
    for container in [*sorted(cluster.nodes), *services.values()]:
        if container not in net["Containers"] and container not in {n["Name"] for n in net["Containers"].values()}:
            run("docker", "network", "connect", network, container)
    connections = json.loads(run("docker", "network", "inspect", network))[0]["Containers"]
    return {name: connections[cid]["IPv4Address"].split("/")[0] for name, cid in services.items()}


def site_config(addresses, namespace):
    site = yaml.safe_load((HERE / "site.example.yaml").read_text(encoding="utf-8"))
    site["namespace"] = namespace
    for k, addr in addresses.items():
        site["external"][k]["addresses"] = [addr + "/32"]
    return site


def local_values(box, addresses, kid):
    browser = f"http://127.0.0.1:{box.port}"
    auth = "http://lucidx-auth:8081"
    jwks = auth + "/oauth2/jwks"
    return {
        "NACOS_SERVER_ADDR": addresses["nacos"] + ":8848",
        "NACOS_USERNAME": "nacos",
        "NACOS_CONFIG_NAMESPACE": "public",
        "NACOS_DISCOVERY_NAMESPACE": "public",
        "NACOS_GROUP": "LUCIDX",
        "DB_HOST": addresses["postgres"],
        "DB_NAME": "lucidx",
        "DB_USERNAME": "postgres",
        "DB_PORT": "5432",
        "STOCK_DB_NAME": "lxstock",
        "STOCK_DB_USERNAME": "postgres",
        "REDIS_NODES": addresses["redis"] + ":6379",
        "REDIS_USERNAME": "",
        "REDIS_SSL": "false",
        "GATEWAY_TRUSTED_PROXIES": "",
        "BFF_TRUSTED_PROXIES": "",
        "BFF_ALLOWED_ORIGINS": browser,
        "AUTH_ACTIVE_KID": kid,
        "AUTH_ISSUER": auth,
        "AUTH_JWKS_URI": jwks,
        "JWT_JWK_SET_URI": jwks,
        "AUTH_WEB_REDIRECT_URI": browser + "/callback",
        "AUTH_WEB_POST_LOGOUT_URI": browser + "/",
        "BFF_AUTH_JWKS_URI": jwks,
        "BFF_AUTH_REDIRECT_URI": browser + "/bff/callback",
        "BFF_AUTH_BASE_URL": auth,
        "BFF_GATEWAY_BASE_URL": "http://lucidx-gateway:8080",
        "AUDIT_REDIS_DURABILITY_CONFIRMED": "true",
        "AUDIT_SYSTEM_BASE_URL": "http://lucidx-system:8082",
        "APISIX_ADMIN_URL": "http://127.0.0.1:9180",
        "APISIX_GATEWAY_URL": "http://127.0.0.1:9080",
    }


def user_data(namespace, box, addresses, images):
    def resource(kind, name, data):
        if kind == "Secret":
            data = {k: base64.b64encode(v.encode()).decode() for k, v in data.items()}
        return {
            "apiVersion": "v1",
            "kind": kind,
            "metadata": {"name": name, "namespace": namespace},
            "immutable": True,
            "data": data,
        }

    with TemporaryDirectory(prefix="lx-kind-") as directory:
        jwks = key_contract(Path(directory)).read_text(encoding="utf-8")
    (kid,) = (k["kid"] for k in json.loads(jwks)["keys"] if "d" in k)
    result = [
        resource("ConfigMap", "lucidx-site-r1", local_values(box, addresses, kid)),
        resource("Secret", "lucidx-signer-r1", {"lucidx-auth.jwks": jwks}),
    ]
    values = tokens(box)
    for role in images:
        if role != render.WEB:
            subset = {k: values[k] for k in render.role_data(role)["secrets"]}
            result.append(resource("Secret", role + "-r1", subset))
    return result


def local_overlay(items):
    # Only adjust dev-only settings on the freshly rendered, non-persistent copy.
    replacements = {
        "SPRING_PROFILES_ACTIVE": "dev",
        "BFF_COOKIE_SECURE": "false",
        "BFF_SESSION_COOKIE_NAME": "lx_session",
        "LUCIDX_APIKEY_RECONCILE_ENABLED": "false",
    }
    for item in items:
        if item["kind"] != "Deployment":
            continue
        container = item["spec"]["template"]["spec"]["containers"][0]
        container["imagePullPolicy"] = "Never"
        for prop in container["env"]:
            if prop["name"] in replacements:
                prop["value"] = replacements[prop["name"]]
        if container["name"] == render.SYSTEM:
            container["env"].append(
                {"name": "SPRING_APPLICATION_JSON", "value": '{"lucidx.apikey.reconcile-enabled":false}'}
            )


def initialize(cluster, box, namespace, images):
    box.infrastructure()
    addresses = attach(cluster, box)
    conf = qs.local_config()
    redis = yaml.safe_load(conf["shared-redis.yaml"])
    redis["spring"]["data"]["redis"]["host"] = addresses["redis"]
    conf["shared-redis.yaml"] = yaml.safe_dump(redis)
    box.config = box.nacos(initialize=True)
    ops_nacos.bootstrap(box.config, conf)
    if render.STOCK in images:
        run("docker", "exec", box.cid("postgres"), "createdb", "-U", "postgres", "lxstock")
    site = site_config(addresses, namespace)
    items = render.render(site, images)
    cluster.apply(items, dry=True)
    print("Server-side dry run passed for", len(items), "production resources", flush=True)
    cluster.apply(user_data(namespace, box, addresses, images), create=True)
    local_overlay(items)
    # Create all policy and DNS entries before starting the processes that use them.
    cluster.apply([x for x in items if x["kind"] != "Deployment"])
    cluster.apply([x for x in items if x["kind"] == "Deployment"])
    return items


def diagnostic(cluster, ns):
    print(cluster.k("-n", ns, "get", "pods", "-o", "wide"), flush=True)
    for pod in cluster.objects("-n", ns, "pods")["items"]:
        for container in pod.get("status", {}).get("containerStatuses", []):
            if container.get("ready"):
                continue
            name = pod["metadata"]["name"]
            try:
                logs = cluster.k("-n", ns, "logs", name, "--tail=350")
                # Only error class names may leave the namespace. Never dump actual parameter values.
                types = re.findall(r"(?:Caused by: |^)([a-zA-Z0-9._$]+(?:Exception|Error))(?=:|$)", logs, re.M)
                print(name, types[-6:], flush=True)
            except subprocess.SubprocessError:
                print(name, "no application logs", flush=True)


@contextmanager
def stack(cluster, tag, *, stock=False):
    images = local_images(cluster, tag, stock=stock)
    namespace = "lx-verify-" + secrets.token_hex(5)
    labels = {"pod-security.kubernetes.io/enforce": "restricted", "lucidx.io/owned": cluster.name}
    with qs.isolated(tag) as box:
        cluster.apply(
            [{"apiVersion": "v1", "kind": "Namespace", "metadata": {"name": namespace, "labels": labels}}], create=True
        )
        print("New isolated namespace", namespace, flush=True)
        try:
            items = initialize(cluster, box, namespace, images)
            yield namespace, box, items, images
        except BaseException:
            diagnostic(cluster, namespace)
            raise
        finally:
            actual = cluster.objects("namespace", namespace)["metadata"]["labels"].get("lucidx.io/owned")
            require(actual == cluster.name and re.fullmatch(r"lx-verify-[0-9a-f]{10}", namespace), "Ownership mismatch")
            cluster.k("delete", "namespace", namespace, "--wait", "--timeout=160s", timeout=180)
