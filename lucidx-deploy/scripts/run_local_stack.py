"""Run LucidX on isolated loopback ports against disposable PostgreSQL and Redis Cluster.

Consumes the same YAML as Nacos using local file imports and Spring's simple discovery client.
No .env files, shared database, pre-existing containers or private registry credentials are needed.
"""

import argparse
import base64
import json
import os
import re
import secrets
import shutil
import socket
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from contextlib import ExitStack, contextmanager
from hashlib import sha256
from http.client import HTTPConnection
from http.cookies import SimpleCookie
from pathlib import Path
from urllib.error import URLError
from urllib.parse import urlencode
from urllib.request import urlopen

import yaml

ROOT = Path(__file__).resolve().parents[2]
DEPLOY = ROOT / "lucidx-deploy"
CONFIG = DEPLOY / "nacos/config"
FRONTEND = ROOT / "lucidx-fe"
SERVICES = ("system", "auth", "gateway", "bff")
LOOPBACK = "127.0.0.1"


def run(*args, **kwargs):
    return subprocess.run(
        args,
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
        timeout=kwargs.pop("timeout", 60),
        **kwargs,
    ).stdout.strip()


def free_ports(names):
    with ExitStack() as stack:
        sockets = {name: stack.enter_context(socket.socket()) for name in names}
        for sock in sockets.values():
            sock.bind((LOOPBACK, 0))
        return {name: sock.getsockname()[1] for name, sock in sockets.items()}


def wait_for(description, check, timeout=100):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            if check():
                return
        except (URLError, ConnectionError, TimeoutError, subprocess.CalledProcessError):
            pass
        time.sleep(0.5)
    raise RuntimeError(f"{description} did not become ready in {timeout}s")


def stop_process(process):
    if process.poll() is None:
        process.terminate()
        try:
            process.wait(15)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(10)


def mapped_port(cid, internal):
    mapped = None

    def published():
        nonlocal mapped
        endpoint = run("docker", "port", cid, str(internal), timeout=5)
        if not endpoint:
            return False
        match = re.fullmatch(r"127\.0\.0\.1:([0-9]{1,5})", endpoint)
        if not match or not 1 <= int(match.group(1)) <= 65535:
            raise RuntimeError("Expected one Docker mapping restricted to IPv4 loopback")
        mapped = match.group(1)
        return True

    wait_for(f"Docker port {internal} on loopback", published, 20)
    return mapped


def container(stack, port, image, args=(), env=None):
    extra_env = [item for key in env or {} for item in ("--env", key)]
    cid = run(
        "docker",
        "run",
        "--rm",
        "-d",
        "-p",
        f"{LOOPBACK}::{port}",
        *extra_env,
        image,
        *args,
        env={**os.environ, **(env or {})},
        timeout=240,
    )
    stack.callback(subprocess.run, ["docker", "rm", "-f", cid], capture_output=True, timeout=30)
    return cid, mapped_port(cid, port)


def redis_settings(topology, port):
    if topology not in {"single", "sentinel"} or not 1 <= int(port) <= 65535:
        raise ValueError("Expected a Single or Sentinel listener on loopback")
    config = yaml.safe_load((CONFIG / "shared-redis.yaml").read_text(encoding="utf-8"))
    redis = config["spring"]["data"]["redis"]
    del redis["cluster"]
    if topology == "single":
        redis.update(host=LOOPBACK, port=int(port))
    else:
        redis["sentinel"] = {
            "master": "lucidx",
            "nodes": [f"{LOOPBACK}:{int(port)}"],
            "password": "${REDIS_SENTINEL_PASSWORD}",
        }
    return config


def start_sentinel(stack, image, secret):
    # Sentinel has to advertise the same address to itself and to the application on the host.
    port = str(free_ports(("redis",))["redis"])
    cid = run(
        "docker",
        "run",
        "--rm",
        "-d",
        "-p",
        f"{LOOPBACK}:{port}:{port}",
        "-p",
        f"{LOOPBACK}::26379",
        image,
        "redis-server",
        "--port",
        port,
        "--appendonly",
        "yes",
        timeout=240,
    )
    stack.callback(subprocess.run, ["docker", "rm", "-f", cid], capture_output=True, timeout=30)
    config = f"port 26379\nrequirepass {secret}\nsentinel monitor lucidx {LOOPBACK} {port} 1\n"
    run("docker", "exec", "-i", cid, "sh", "-c", "umask 077 && cat > /tmp/sentinel.conf", input=config)
    run("docker", "exec", "-d", cid, "redis-server", "/tmp/sentinel.conf", "--sentinel")

    def discovered():
        reply = run(
            "docker",
            "exec",
            "--env",
            "REDISCLI_AUTH",
            cid,
            "redis-cli",
            "-e",
            "-p",
            "26379",
            "SENTINEL",
            "get-master-addr-by-name",
            "lucidx",
            env={**os.environ, "REDISCLI_AUTH": secret},
        )
        return reply.splitlines() == [LOOPBACK, port]

    wait_for("Sentinel discovery", discovered, 20)
    return cid, port


def start_infrastructure(stack, password, topology="cluster", sentinel_secret=None):
    pg, pg_port = container(
        stack,
        5432,
        os.getenv("LUCIDX_PG_IMAGE", "postgres:16-alpine"),
        env={"POSTGRES_PASSWORD": password, "POSTGRES_DB": "lucidx"},
    )
    image = os.getenv("LUCIDX_REDIS_IMAGE", "redis:7.4-alpine")
    if topology == "sentinel" and sentinel_secret:
        redis, redis_port = start_sentinel(stack, image, sentinel_secret)
    elif topology in {"single", "cluster"}:
        enabled = "yes" if topology == "cluster" else "no"
        redis, redis_port = container(
            stack, 6379, image, ("redis-server", "--cluster-enabled", enabled, "--appendonly", "yes")
        )
    else:
        raise ValueError("Unknown Redis topology or missing Sentinel credentials")

    def cli(*args):
        port = redis_port if topology == "sentinel" else "6379"
        return run("docker", "exec", redis, "redis-cli", "-e", "-p", port, *args)

    wait_for(
        "PostgreSQL",
        lambda: (
            "accepting connections"
            in run("docker", "exec", pg, "pg_isready", "-h", LOOPBACK, "-U", "postgres", "-d", "lucidx")
        ),
    )
    wait_for("Redis", lambda: cli("PING") == "PONG")
    if topology != "cluster":
        return pg, pg_port, redis, redis_port
    cli("CONFIG", "SET", "cluster-announce-ip", LOOPBACK, "cluster-announce-port", redis_port)
    cli("CLUSTER", "ADDSLOTSRANGE", "0", "16383")
    wait_for("Redis Cluster", lambda: "cluster_state:ok" in cli("CLUSTER", "INFO"))
    return pg, pg_port, redis, redis_port


def jar_path(service):
    pom = ET.parse(ROOT / "pom.xml")
    version = pom.findtext("{*}version") or pom.findtext("{*}parent/{*}version")
    artifact = f"lucidx-{service}"
    jar = ROOT / "lucidx-services" / artifact / "target" / f"{artifact}-{version}.jar"
    if not jar.is_file():
        raise FileNotFoundError(f"Build the service with Maven first: {jar}")
    return jar


def service_environment(name, ports, pg_port, redis_port, pg_password, internal, client_secret):
    urls = {key: f"http://{LOOPBACK}:{port}" for key, port in ports.items()}
    imports = ("application-common", "shared-db" if name == "system" else "shared-redis", f"lucidx-{name}")
    properties = {
        "server.address": LOOPBACK,
        "server.port": ports[name],
        "spring.profiles.active": "dev",
        "spring.cloud.nacos.config.enabled": False,
        "spring.cloud.nacos.discovery.enabled": False,
        "spring.cloud.nacos.server-addr": f"{LOOPBACK}:1",
        "spring.config.additional-location": ",".join((CONFIG / f"{item}.yaml").as_uri() for item in imports),
        "spring.cloud.discovery.client.simple.instances": {f"lucidx-{key}": [{"uri": urls[key]}] for key in SERVICES},
        "lucidx.apikey.reconcile-enabled": False,
    }
    env = {
        key: value
        for key, value in os.environ.items()
        if key.upper()
        in {
            "PATH",
            "JAVA_HOME",
            "SYSTEMROOT",
            "WINDIR",
            "TEMP",
            "TMP",
            "USERPROFILE",
            "HOME",
            "LANG",
            "TZ",
            "LOCALAPPDATA",
        }
    }
    env.update(
        {
            "SPRING_APPLICATION_JSON": json.dumps(properties),
            "NACOS_GROUP": "LUCIDX",
            "INTERNAL_API_TOKEN": internal,
            "AUTH_ISSUER": urls["auth"],
            "AUTH_JWKS_URI": urls["auth"] + "/oauth2/jwks",
            "JWT_JWK_SET_URI": urls["auth"] + "/oauth2/jwks",
            "AUDIT_REDIS_DURABILITY_CONFIRMED": "true",
            "AUDIT_SYSTEM_BASE_URL": urls["system"],
        }
    )
    if name == "system":
        env.update(
            DB_HOST=LOOPBACK,
            DB_PORT=pg_port,
            DB_USERNAME="postgres",
            DB_PASSWORD=pg_password,
            DB_NAME="lucidx",
            LUCIDX_APIKEY_MASTER_KEY=base64.b64encode(secrets.token_bytes(32)).decode(),
        )
    else:
        env["REDIS_NODES"] = f"{LOOPBACK}:{redis_port}"
    if name == "gateway":
        env["GATEWAY_ACCEPT_TRACEPARENT"] = "true"
    if name == "auth":
        env.update(
            AUTH_WEB_CLIENT_SECRET=secrets.token_urlsafe(32), AUTH_SERVICE_CLIENT_SECRET=secrets.token_urlsafe(32)
        )
    if name in ("auth", "bff"):
        env.update(
            BFF_AUTH_CLIENT_SECRET=client_secret,
            BFF_ALLOWED_ORIGINS=urls["frontend"],
            BFF_AUTH_REDIRECT_URI=urls["frontend"] + "/bff/callback",
            BFF_AUTH_BASE_URL=urls["auth"],
            BFF_AUTH_JWKS_URI=env["AUTH_JWKS_URI"],
            BFF_GATEWAY_BASE_URL=urls["gateway"],
        )
    return env


def launch_args(name, jar, extensions):
    if extensions is None:
        return ["-jar", str(jar)]
    if name != "system" or not extensions.is_absolute() or "," in str(extensions):
        raise ValueError("Only System may load a single absolute extension directory")
    return [f"-Dloader.path={extensions}", "-cp", str(jar), "org.springframework.boot.loader.launch.PropertiesLauncher"]


def start_service(stack, name, log_dir, env, extensions=None):
    log = stack.enter_context((log_dir / f"{name}.log").open("wb"))
    # The smoke stack keeps its own build snapshot. Windows locks opened JARs.
    jar = Path(shutil.copy2(jar_path(name), log_dir / f"{name}.jar"))
    stack.callback(jar.unlink, missing_ok=True)
    process = subprocess.Popen(
        [
            "java",
            "-XX:ActiveProcessorCount=2",
            "-Xmx512m",
            "-Dfile.encoding=UTF-8",
            *launch_args(name, jar, extensions),
        ],
        env=env,
        cwd=log_dir,
        stdout=log,
        stderr=subprocess.STDOUT,
    )
    stack.callback(stop_process, process)
    return process


def check_service(process, port, log_path):
    if process.poll() is not None:
        raise RuntimeError(f"Service exited with {process.returncode}. Inspect {log_path}")
    with urlopen(f"http://{LOOPBACK}:{port}/actuator/health", timeout=3) as response:
        return response.status == 200 and json.load(response)["status"] == "UP"


def seed_admin(pg, password):
    sql = (DEPLOY / "sql/dev/seed-platform-admin.sql").read_text(encoding="utf-8")
    # Separate enterprise principal for tests. The platform-wide view must remain read-only.
    sql += """
BEGIN;
INSERT INTO lx_sys_tenant(id, tenant_code, tenant_name) VALUES (2, 'fixture', '集成测试租户');
INSERT INTO lx_sys_user(id, tenant_id, username, password_hash, nickname)
VALUES (10002, 2, 'admin', crypt(:'dev_password', gen_salt('bf', 10)), '企业管理员');
INSERT INTO lx_sys_role(id, tenant_id, role_code, role_name, data_scope, protected)
VALUES (20002, 2, 'TENANT_ADMIN', '企业管理员', 'ALL', TRUE);
INSERT INTO lx_sys_user_role VALUES (10002, 20002);
INSERT INTO lx_sys_tenant_resource (tenant_id, resource_id)
SELECT 2, id FROM lx_sys_resource WHERE id < 100000 AND scope='T' AND status='ACTIVE';
INSERT INTO lx_sys_role_resource (role_id, resource_id)
SELECT 20002, resource_id FROM lx_sys_tenant_resource WHERE tenant_id=2;
COMMIT;
"""
    run(
        "docker",
        "exec",
        "-i",
        "--env",
        "LX_DEV_ADMIN_PASSWORD",
        pg,
        "psql",
        "-X",
        "-v",
        "ON_ERROR_STOP=1",
        "-U",
        "postgres",
        "-d",
        "lucidx",
        input=sql,
        env={**os.environ, "LX_DEV_ADMIN_PASSWORD": password},
    )


@contextmanager
def local_stack(
    *,
    service_overrides=None,
    started=None,
    service_client=None,
    extensions=None,
    bff_client=None,
    internal_token=None,
    metrics=None,
    structured_logs=False,
    redis_topology="cluster",
):
    for name in SERVICES:
        jar_path(name)
    log_dir = ROOT / ".tmp/local-stack" / secrets.token_hex(5)
    log_dir.mkdir(parents=True)
    print(f"Local logs: {log_dir}", flush=True)
    pg_password = secrets.token_urlsafe(32)
    internal = internal_token or secrets.token_urlsafe(32)
    client_secret = bff_client or secrets.token_urlsafe(32)
    admin = secrets.token_urlsafe(24)
    with ExitStack() as stack:
        sentinel_secret = secrets.token_urlsafe(32) if redis_topology == "sentinel" else None
        pg, pg_port, redis, redis_port = start_infrastructure(stack, pg_password, redis_topology, sentinel_secret)
        local_redis = log_dir / "shared-redis.yaml"
        if redis_topology != "cluster":
            port = redis_port
            if redis_topology == "sentinel":
                port = mapped_port(redis, 26379)
            settings = redis_settings(redis_topology, port)
            local_redis.write_text(yaml.safe_dump(settings), encoding="utf-8")
        listeners = [f"{name}-metrics" for name in SERVICES] if metrics is not None else []
        ports = free_ports((*SERVICES, "frontend", *listeners))
        processes = {}
        for name in SERVICES:
            env = service_environment(name, ports, pg_port, redis_port, pg_password, internal, client_secret)
            if name != "system" and redis_topology != "cluster":
                original = (CONFIG / "shared-redis.yaml").as_uri()
                env["SPRING_APPLICATION_JSON"] = env["SPRING_APPLICATION_JSON"].replace(original, local_redis.as_uri())
                del env["REDIS_NODES"]
                if sentinel_secret:
                    env["REDIS_SENTINEL_PASSWORD"] = sentinel_secret
            if metrics is not None:
                token = secrets.token_urlsafe(32)
                port = ports[f"{name}-metrics"]
                env.update(LUCIDX_METRICS_ENABLED="true", LUCIDX_METRICS_TOKEN=token, LUCIDX_METRICS_PORT=str(port))
                metrics[name] = (port, token)
            if structured_logs:
                env["SPRING_PROFILES_INCLUDE"] = "json"
            if name == "auth" and service_client:
                env["AUTH_SERVICE_CLIENT_SECRET"] = service_client
            if service_overrides and name in service_overrides:
                config = json.loads(env["SPRING_APPLICATION_JSON"])
                config.update(service_overrides[name])
                env["SPRING_APPLICATION_JSON"] = json.dumps(config)
            loaded = extensions if name == "system" else None
            processes[name] = start_service(stack, name, log_dir, env, loaded)
        for name, process in processes.items():
            wait_for(name, lambda: check_service(process, ports[name], log_dir / f"{name}.log"), 150)
            print(f"{name} UP on {ports[name]}", flush=True)
        seed_admin(pg, admin)
        if started is not None:
            started(processes)
        if redis_topology == "sentinel":
            ports["redis-cli"] = int(redis_port)
        yield ports, admin, pg, redis, log_dir


def authorization_probes(request, admin, ports, bff_client, internal_token):
    redirect = f"http://{LOOPBACK}:{ports['frontend']}/bff/callback"
    basic = base64.b64encode(("lucidx-bff:" + bff_client).encode()).decode()
    headers = {"Content-Type": "application/x-www-form-urlencoded", "Authorization": "Basic " + basic}

    def issue():
        verifier = secrets.token_urlsafe(32)
        challenge = base64.urlsafe_b64encode(sha256(verifier.encode()).digest()).decode().rstrip("=")
        authorization = request(
            "auth",
            "POST",
            "/internal/bff/authorize",
            code=0,
            headers={"Content-Type": "application/json", "X-Lx-Internal-Token": internal_token},
            body=json.dumps(
                {
                    "tenantCode": "fixture",
                    "username": "observer",
                    "password": admin,
                    "clientId": "lucidx-bff",
                    "clientSecret": bff_client,
                    "redirectUri": redirect,
                    "scope": "openid profile api",
                    "state": secrets.token_urlsafe(32),
                    "nonce": secrets.token_urlsafe(32),
                    "codeChallenge": challenge,
                    "codeChallengeMethod": "S256",
                }
            ),
        )
        return urlencode(
            {
                "grant_type": "authorization_code",
                "code": authorization["code"],
                "redirect_uri": redirect,
                "code_verifier": verifier,
            }
        )

    def exchange(form, expected=200):
        return request("auth", "POST", "/oauth2/token", headers=headers, body=form, expected=expected)

    def refresh(token, expected=200):
        return exchange(urlencode({"grant_type": "refresh_token", "refresh_token": token}), expected)

    once = issue()
    exchange(once)
    exchange(once, 400)
    active = exchange(issue())
    rotated = refresh(active["refresh_token"])
    if not rotated.get("id_token") or active["refresh_token"] == rotated.get("refresh_token"):
        raise RuntimeError("OIDC token response did not rotate the refresh credential")
    refresh(active["refresh_token"], 400)
    request(
        "auth",
        "POST",
        "/oauth2/revoke",
        headers=headers,
        body=urlencode({"token": rotated["refresh_token"], "token_type_hint": "refresh_token"}),
    )
    refresh(rotated["refresh_token"], 400)
    print(
        "Authorization probe passed: code single use, OIDC refresh, replaced and revoked credentials rejected.",
        flush=True,
    )


def require_trace(value):
    if not value or not re.fullmatch("[0-9a-f]{32}", value) or value in {"0" * 32, "a" * 32, "b" * 32}:
        raise RuntimeError("Expected one new trace identifier at the public edge")
    return value


def has_trace(path, value, tenant=None):
    with path.open(encoding="utf-8", errors="replace") as stream:
        for line in stream:
            if value not in line or not line.startswith("{"):
                continue
            try:
                record = json.loads(line)
            except json.JSONDecodeError:
                # Async appenders may still be writing the last line. The caller retries until timeout.
                continue
            if record.get("traceId") != value or not record.get("message", "").startswith("HTTP_REQUEST status="):
                continue
            if tenant is None or record.get("tenantCode") == tenant:
                return True
    return False


def verify_trace_flow(pg, logs, login, listing):
    if login == listing:
        raise RuntimeError("Different requests unexpectedly shared a trace")
    if logs is not None:
        for name in ("auth", "system", "bff"):
            wait_for(f"{name} login trace", lambda: has_trace(logs / f"{name}.log", login), 12)
        for name in ("bff", "gateway", "system"):
            wait_for(f"{name} tenant trace", lambda: has_trace(logs / f"{name}.log", listing, "fixture"), 12)

    def delivered():
        count = run(
            "docker",
            "exec",
            "-i",
            pg,
            "psql",
            "-X",
            "-At",
            "-v",
            "ON_ERROR_STOP=1",
            "-U",
            "postgres",
            "-d",
            "lucidx",
            "-v",
            f"trace={login}",
            input="""
SELECT count(DISTINCT source) FROM lx_sys_audit_event
WHERE tenant_id = 2 AND source IN ('BFF', 'AUTH') AND outcome = 'SUCCESS'
  AND event_json ->> 'traceId' = :'trace';
""",
        )
        return count == "2"

    wait_for("Both Auth and BFF audit deliveries", delivered, 30)
    print("Trace probe passed. Login and business traces are distinct. Auth and BFF audit receipts agreed.", flush=True)


def security_probes(ports, admin, pg, redis, service_client, bff_client, internal_token, logs=None):
    """Probe only this stack, after browser tests. No tokens, cookies or bodies in diagnostics."""
    jar = SimpleCookie()
    traces = []
    redis_cli = ("docker", "exec", redis, "redis-cli", "-e", "-p", str(ports.get("redis-cli", 6379)))

    def request(name, method, path, *, headers=None, body=None, expected=200, code=None, retry=False, rotated=False):
        connection = HTTPConnection(LOOPBACK, ports[name], timeout=12)
        try:
            fields = dict(headers or {})
            if name == "bff":
                fields["X-Lx-Trace-Id"] = "a" * 32
                fields["traceparent"] = "00-" + "b" * 32 + "-00f067aa0ba902b7-01"
                fields["baggage"] = "tenantCode=forged"
            if name == "bff" and jar:
                fields["Cookie"] = "; ".join(coded.OutputString(attrs=[]) for coded in jar.values())
            connection.request(method, path, headers=fields, body=body)
            response = connection.getresponse()
            raw = response.read()
            if name == "bff":
                traces.append(require_trace(response.getheader("X-Lx-Trace-Id")))
                for key, item in response.getheaders():
                    if key.lower() == "set-cookie":
                        jar.load(item)
            if expected == 400 and path == "/oauth2/token" and json.loads(raw).get("error") != "invalid_grant":
                raise RuntimeError("OAuth2 rejection was not invalid_grant")
            if rotated and response.getheader("X-Lx-Session-Rotated") != "true":
                raise RuntimeError(f"Automatic session rotation did not notify the browser (HTTP {response.status})")
            if response.status != expected or (retry and response.getheader("Retry-After") != "1"):
                raise RuntimeError(f"{name} {path} expected {expected}, received {response.status}, retry={retry}")
            if code is not None:
                payload = json.loads(raw)
                if payload.get("code") != code:
                    raise RuntimeError(f"{name} {path} expected business code {code}, received {payload.get('code')}")
                return payload.get("data")
            return json.loads(raw) if expected == 200 and raw else None
        finally:
            connection.close()

    def token():
        basic = base64.b64encode(("lucidx-service:" + service_client).encode()).decode()
        return request(
            "auth",
            "POST",
            "/oauth2/token",
            headers={"Content-Type": "application/x-www-form-urlencoded", "Authorization": "Basic " + basic},
            body="grant_type=client_credentials",
        )["access_token"]

    # Use this disposable database only. One role, one grant, no organization permissions.
    run(
        "docker",
        "exec",
        "-i",
        pg,
        "psql",
        "-X",
        "-v",
        "ON_ERROR_STOP=1",
        "-U",
        "postgres",
        "-d",
        "lucidx",
        input="""
BEGIN;
INSERT INTO lx_sys_user (id, tenant_id, username, password_hash)
SELECT 10003, 2, 'observer', password_hash FROM lx_sys_user WHERE id = 10002;
INSERT INTO lx_sys_role (id, tenant_id, role_code, role_name, data_scope)
VALUES (20003, 2, 'OBSERVER', '观察员', 'SELF');
INSERT INTO lx_sys_user_role VALUES (10003, 20003);
INSERT INTO lx_sys_role_resource VALUES (20003, 1300);
COMMIT;
""",
    )
    authorization_probes(request, admin, ports, bff_client, internal_token)
    roles = "/bff/api/system/role/page?pageNum=1&pageSize=1"
    csrf = request("bff", "GET", "/bff/auth/csrf", code=0)
    request(
        "bff",
        "POST",
        "/bff/auth/login",
        headers={"Content-Type": "application/json", "X-CSRF-Token": csrf["csrfToken"]},
        body=json.dumps({"tenantCode": "fixture", "username": "observer", "password": admin}),
        code=0,
    )
    request("bff", "GET", roles, code=0)
    verify_trace_flow(pg, logs, traces[-2], traces[-1])
    request("bff", "GET", "/bff/api/system/organization/page?pageNum=1&pageSize=1", expected=403, code=403)
    print("Method security probe passed: granted list 200, ungranted list 403.", flush=True)

    # Only the disposable cache is modified. Both real tokens still have to pass Auth validation.
    old_cookie = jar["lx_session"].value
    old_csrf = request("bff", "GET", "/bff/auth/session", code=0)["csrfToken"]
    key = "lucidx:bff:session:v2:{" + sha256(old_cookie.encode()).hexdigest() + "}"
    updated = run(*redis_cli, "HSET", key, "accessAt", "1")
    if updated != "0":
        raise RuntimeError("Expected existing V2 session hash")
    request("bff", "GET", roles, code=0, rotated=True)
    current = request("bff", "GET", "/bff/auth/session", code=0)
    if jar["lx_session"].value == old_cookie or current["csrfToken"] == old_csrf:
        raise RuntimeError("Rotation retained an old cookie or CSRF value")
    request("bff", "POST", "/bff/auth/logout", headers={"X-CSRF-Token": old_csrf}, expected=403, code=403)
    request("bff", "POST", "/bff/auth/logout", headers={"X-CSRF-Token": current["csrfToken"]}, code=0)
    jar["lx_session"] = old_cookie
    request("bff", "GET", "/bff/auth/session", expected=401, code=401)
    print("Session rotation probe passed: fresh cookie and CSRF, old CSRF 403, revoked alias 401.", flush=True)
    jar.clear()

    csrf = request("bff", "GET", "/bff/auth/csrf", code=0)
    request(
        "bff",
        "POST",
        "/bff/auth/login",
        headers={"Content-Type": "application/json", "X-CSRF-Token": csrf["csrfToken"]},
        body=json.dumps({"tenantCode": "fixture", "username": "admin", "password": admin}),
        code=0,
    )
    request("bff", "GET", roles, code=0, headers={"X-Tenant-ID": "1"})
    run(
        "docker",
        "exec",
        pg,
        "psql",
        "-X",
        "-v",
        "ON_ERROR_STOP=1",
        "-U",
        "postgres",
        "-d",
        "lucidx",
        "-c",
        "update lx_sys_tenant set session_version=session_version+1 where id=2",
    )
    request("bff", "GET", roles, code=1103)
    print("Session probe passed: unchanged token rejected after tenant version increment.", flush=True)

    request("gateway", "GET", "/internal/tenant", expected=404)
    blocked = {"Authorization": "Bearer " + token()}
    request("gateway", "POST", "/api/auth/logout", headers=blocked, code=0)
    request("gateway", "POST", "/api/auth/logout", headers=blocked, expected=401, code=401)
    valid = {"Authorization": "Bearer " + token()}
    # No proxy route exists at this path. The authenticated request reaches routing only if revocation allows it.
    request("gateway", "GET", "/probe/no-route", headers=valid, expected=404)
    run(*redis_cli, "CLIENT", "PAUSE", "4500", "ALL")
    request("gateway", "GET", "/probe/no-route", headers=valid, expected=503, code=1005, retry=True)
    wait_for("redis resume", lambda: run(*redis_cli, "PING") == "PONG", 10)
    request("gateway", "GET", "/probe/no-route", headers=valid, expected=404)
    print("Revocation probe passed: logout 200/401, Redis pause 503 + Retry-After, recovery confirmed.", flush=True)


def seed_saas_fixture(pg):
    sql = (DEPLOY / "sql/dev/seed-saas-e2e.sql").read_text(encoding="utf-8")
    run("docker", "exec", "-i", pg, "psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", "lucidx", input=sql)


def browser_tests(mode, ports, admin, extra=None):
    environment = {
        **os.environ,
        "CI": "1",
        "LUCIDX_E2E": "1",
        "E2E_SKIP_WEBSERVER": "0",
        "LUCIDX_BFF_PORT": str(ports["bff"]),
        "E2E_BASE_URL": f"http://{LOOPBACK}:{ports['frontend']}",
        "E2E_TENANT_CODE": "platform",
        "E2E_BUSINESS_TENANT_CODE": "fixture",
        "E2E_USERNAME": "admin",
        "E2E_PASSWORD": admin,
        "VITE_BFF_BASE_URL": "/bff",
        "VITE_API_BASE_URL": "/bff/api",
        "VITE_USE_DEMO_NAVIGATION": "false",
        **(extra or {}),
    }
    if mode in {"stack", "saas"}:
        environment["E2E_PROVISION_OPERATOR"] = "provisioner"
    npm = shutil.which("npm.cmd" if os.name == "nt" else "npm")
    command = [npm, "run", "test:e2e:" + mode]
    return subprocess.run(command, env=environment, cwd=FRONTEND, timeout=900).returncode


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--redis", choices=["single", "sentinel", "cluster"], default="cluster")
    parser.add_argument("mode", choices=["smoke", "stack", "saas", "probes"], default="smoke", nargs="?")
    args = parser.parse_args()
    service_client, bff_client, internal_token = (secrets.token_urlsafe(32) for _ in range(3))
    include_saas = args.mode in {"stack", "saas"}
    overrides = {}
    if include_saas:
        overrides["system"] = {
            "lucidx.business.asset.enabled": True,
            "lucidx.provisioning.enabled": True,
            "lucidx.storage.enabled": True,
            "lucidx.notify.enabled": True,
        }

    with local_stack(
        service_client=service_client,
        service_overrides=overrides,
        bff_client=bff_client,
        internal_token=internal_token,
        structured_logs=True,
        redis_topology=args.redis,
    ) as (ports, admin, pg, redis, logs):
        if include_saas:
            seed_saas_fixture(pg)
        status = 0 if args.mode == "probes" else browser_tests(args.mode, ports, admin)
        if status == 0 and args.mode in {"stack", "probes"}:
            security_probes(ports, admin, pg, redis, service_client, bff_client, internal_token, logs)
        return status


if __name__ == "__main__":
    sys.exit(main())
