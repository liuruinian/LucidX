"""Exercise a fixed, TLS-verified status route on a disposable Docker bridge."""

import base64
import hmac
import json
import os
import secrets
import shutil
import subprocess
import tempfile
from contextlib import ExitStack
from email.utils import formatdate
from pathlib import Path

import run_local_stack as local
import yaml
from prepare_extensions import MODULES, prepare
from verify_extensions import STATUS_PATH, settings, sql

JAVA = "eclipse-temurin:21-jre"
APISIX = "apache/apisix:3.21.0-debian"
SYSTEM = "lucidx-system.lucidx.svc.cluster.local"
ROUTE = local.DEPLOY / "apisix-cluster/extensions/status.yaml"


def certificate(folder, host):
    # The host does not need an OpenSSL installation. Neither private key enters a service image.
    user = [] if os.name == "nt" else ["--user", f"{os.getuid()}:{os.getgid()}"]
    local.run(
        "docker",
        "run",
        "--rm",
        "--network",
        "none",
        *user,
        "-v",
        f"{folder}:/out",
        "--entrypoint",
        "openssl",
        JAVA,
        "req",
        "-x509",
        "-newkey",
        "rsa:2048",
        "-noenc",
        "-days",
        "1",
        "-subj",
        f"/CN={host}",
        "-addext",
        f"subjectAltName=DNS:{host},DNS:localhost",
        "-out",
        "/out/cert.pem",
        "-keyout",
        "/out/key.pem",
        timeout=240,
    )


def start(stack, network, image, args, *, env=None, command=()):
    flags = [entry for key in env or {} for entry in ("--env", key)]
    cid = local.run(
        "docker",
        "run",
        "-d",
        "--network",
        network,
        *args,
        *flags,
        image,
        *command,
        env={**os.environ, **(env or {})},
        timeout=240,
    )
    stack.callback(local.run, "docker", "rm", "-f", cid)
    return cid


def system(stack, network, folder, postgres_password, proof):
    certificate(folder, SYSTEM)
    prepare(MODULES, folder / "lib", ["integration"])
    shutil.copy2(local.jar_path("system"), folder / "system.jar")
    imports = []
    for name in ("application-common", "shared-db", "lucidx-system"):
        config = local.CONFIG / f"{name}.yaml"
        shutil.copy2(config, folder / config.name)
        imports.append("file:/opt/lucidx/" + config.name)

    ports = local.free_ports((*local.SERVICES, "frontend"))
    env = local.service_environment(
        "system", ports, "5432", "6379", postgres_password, secrets.token_urlsafe(36), secrets.token_urlsafe(36)
    )
    properties = json.loads(env["SPRING_APPLICATION_JSON"])
    properties.update(settings(["integration"]))
    properties.update(
        {
            "spring.config.additional-location": ",".join(imports),
            "server.port": 8443,
            "server.address": "0.0.0.0",
            "server.ssl.enabled": True,
            "server.ssl.certificate": "file:/opt/lucidx/cert.pem",
            "server.ssl.certificate-private-key": "file:/opt/lucidx/key.pem",
            "lucidx.extensions.integration.edge-token": proof,
        }
    )
    service = {
        name: value
        for name, value in env.items()
        if name.startswith(("DB_", "LUCIDX_", "INTERNAL_", "NACOS_", "AUTH_", "JWT_", "AUDIT_"))
    }
    service["SPRING_APPLICATION_JSON"] = json.dumps(properties)
    service["DB_HOST"] = "postgres"
    service["STORAGE_ROOT"] = "/tmp/local-files"
    return start(
        stack,
        network,
        JAVA,
        ["--network-alias", SYSTEM, "-v", f"{folder}:/opt/lucidx:ro"],
        env=service,
        command=[
            "java",
            "-XX:ActiveProcessorCount=2",
            "-Xmx512m",
            "-Dloader.path=/opt/lucidx/lib",
            "-cp",
            "/opt/lucidx/system.jar",
            "org.springframework.boot.loader.launch.PropertiesLauncher",
        ],
    )


def edge(stack, network, folder, trusted, proof, credentials):
    certificate(folder, "localhost")
    route = yaml.safe_load(ROUTE.read_text(encoding="utf-8"))
    route["upstream"]["tls"]["ca_certs"] = [trusted]
    config = {
        "deployment": {"role": "data_plane", "role_data_plane": {"config_provider": "yaml"}},
        "apisix": {"node_listen": 9080, "ssl": {"enable": True, "listen": [{"port": 9443}]}},
        "nginx_config": {"worker_processes": 1, "envs": ["LUCIDX_EDGE_TOKEN"]},
        "plugins": ["hmac-auth", "acl", "proxy-rewrite"],
    }
    dynamic = {
        "routes": [route],
        "ssls": [
            {
                "id": "fixture",
                "sni": "localhost",
                "cert": (folder / "cert.pem").read_text(encoding="ascii"),
                "key": (folder / "key.pem").read_text(encoding="ascii"),
            }
        ],
        "consumers": [
            {
                "username": key,
                "labels": {"lucidx-managed": "false" if key == "unmanaged" else "true"},
                "plugins": {"hmac-auth": {"key_id": key, "secret_key": value}},
            }
            for key, value in credentials.items()
        ],
    }
    mounts = []
    for name, document in (("config.yaml", config), ("apisix.yaml", dynamic)):
        path = folder / name
        path.write_text(yaml.safe_dump(document) + "#END\n", encoding="utf-8", newline="\n")
        mounts.extend(["-v", f"{path}:/usr/local/apisix/conf/{name}:ro"])

    return start(stack, network, APISIX, ["--network-alias", "edge", *mounts], env={"LUCIDX_EDGE_TOKEN": proof})


def registration(pg):
    sql(
        pg,
        """
        insert into lx_sys_tenant(id, tenant_code, tenant_name) values (2, 'fixture', '独立接入测试');
        insert into lx_sys_user(id, tenant_id, username, password_hash) values (91, 2, 'operator', '!');
        insert into apisix_ak_custom_binds (
          id, tenant_id, customer_code, customer_name, app_key, secret_key, user_id, bind_status, sync_status
        ) values (9410, 2, 'org9410', 'test', 'bound9410', 'AK:disabled', 91, 1, 'SYNCED');
        insert into lx_integration_grant (
          id, tenant_id, owner_user_id, bind_id, bound_user_id, bind_version, label, channel,
          delivery_id, created_by, updated_by
        ) select 2205, 2, 91, id, user_id, version, 'fixture', 'IN_APP', gen_random_uuid(), '91', '91'
          from apisix_ak_custom_binds where id = 9410;
    """,
    )


def request(host, headers, expected):
    fields = "".join(f"{name}: {value}\n" for name, value in headers.items())
    response = local.run(
        "docker",
        "exec",
        "-i",
        host,
        "curl",
        "--silent",
        "--show-error",
        "--max-time",
        "12",
        "--cacert",
        "/tmp/edge-cert.pem",
        "--connect-to",
        "localhost:9443:edge:9443",
        "--header",
        "@-",
        "--include",
        "--http1.1",
        "--write-out",
        "\\n%{http_code}",
        "https://localhost:9443" + STATUS_PATH,
        input=fields,
    )
    content, actual = response.rsplit("\n", 1)
    if int(actual) != expected:
        raise RuntimeError(f"Expected HTTP {expected}, received {actual}")
    if expected == 200:
        head, payload = content.split("\n\n", 1)
        envelope = json.loads(payload)
        status = envelope["data"]
        if envelope["code"] != 0 or status["state"] != "ACTIVE" or status["label"] != "fixture":
            raise RuntimeError("Signed status request returned an invalid envelope")
        if set(status) != {"id", "state", "label"} or "no-store" not in head.lower():
            raise RuntimeError("Status must be non-cacheable and limited to public fields")


def signed(consumer, credentials):
    date = formatdate(usegmt=True)
    payload = f"{consumer}\nGET {STATUS_PATH}\ndate: {date}\n".encode()
    signature = base64.b64encode(hmac.digest(credentials[consumer].encode(), payload, "sha256")).decode()
    return {
        "Date": date,
        "Authorization": f'Signature keyId="{consumer}",algorithm="hmac-sha256",'
        f'headers="@request-target date",signature="{signature}"',
    }


def check_logs(cid, values):
    result = subprocess.run(
        ["docker", "logs", cid], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, check=True, timeout=15
    )
    if any(value.encode() in result.stdout for value in values):
        raise RuntimeError("Deployment logged a test credential")
    return result.stdout.decode("utf-8", errors="replace")


def check_running(cid, description, values):
    if local.run("docker", "inspect", "-f", "{{.State.Running}}", cid) != "true":
        log = check_logs(cid, values)
        reasons = [line for line in log.splitlines() if "Caused by:" in line or "ERROR" in line or "ERROR:" in line]
        failure = reasons[-1].split(":", 2)[0][:120] if reasons else "review startup configuration"
        raise RuntimeError(f"{description} exited: {failure}")


def probe(stack, directory):
    network = local.run("docker", "network", "create", "--internal", "lx-status-" + secrets.token_hex(6))
    stack.callback(local.run, "docker", "network", "rm", network)
    password, proof = secrets.token_urlsafe(40), secrets.token_urlsafe(40)
    credentials = {consumer: secrets.token_urlsafe(32) for consumer in ("bound9410", "other", "unmanaged")}
    secrets_to_check = (password, proof, *credentials.values())

    pg = start(
        stack,
        network,
        "postgres:16-alpine",
        ["--network-alias", "postgres"],
        env={"POSTGRES_DB": "lucidx", "POSTGRES_PASSWORD": password},
    )
    local.wait_for(
        "database",
        lambda: (
            "accepting connections"
            in local.run("docker", "exec", pg, "pg_isready", "-h", local.LOOPBACK, "-d", "lucidx", "-U", "postgres")
        ),
    )

    backend, gateway = directory / "system", directory / "edge"
    backend.mkdir()
    gateway.mkdir()
    host = system(stack, network, backend, password, proof)
    ca = (backend / "cert.pem").read_text(encoding="ascii")
    proxy = edge(stack, network, gateway, ca, proof, credentials)

    def ready():
        check_running(host, "System", secrets_to_check)
        check_running(proxy, "APISIX", secrets_to_check)
        health = local.run(
            "docker",
            "exec",
            host,
            "curl",
            "--silent",
            "--fail",
            "--max-time",
            "5",
            "--cacert",
            "/opt/lucidx/cert.pem",
            "https://localhost:8443/actuator/health",
        )
        return json.loads(health)["status"] == "UP"

    local.wait_for("System TLS", ready, 120)
    registration(pg)
    print("System TLS, APISIX and PostgreSQL ready.", flush=True)
    local.run("docker", "cp", gateway / "cert.pem", f"{host}:/tmp/edge-cert.pem")

    request(host, {}, 401)
    request(host, signed("unmanaged", credentials), 403)
    print("Missing HMAC and unauthorized label denied.", flush=True)

    request(host, signed("other", credentials) | {"X-Consumer-Username": "bound9410"}, 403)
    request(host, signed("bound9410", credentials) | {"X-Lx-Edge-Token": secrets.token_urlsafe(40)}, 200)
    request(host, signed("bound9410", credentials) | {"Cookie": "browser=disabled"}, 401)
    sql(pg, "update apisix_ak_custom_binds set version = version + 1 where id = 9410;")
    request(host, signed("bound9410", credentials), 403)
    for cid in (proxy, host):
        check_logs(cid, secrets_to_check)
    print("Header replacement, TLS forwarding, bound status, cookie rejection, revocation and log checks passed.")


if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as work, ExitStack() as cleanup:
        probe(cleanup, Path(work))
