"""Build and exercise a unique disposable LucidX Compose stack on local loopback."""

import argparse
import base64
import hashlib
import json
import os
import re
import secrets
import subprocess
import sys
import time
from contextlib import contextmanager
from getpass import getpass
from http.client import HTTPConnection
from http.cookies import SimpleCookie

import local_engine
import ops_nacos
import run_local_stack as stack
import runtime_lock
import yaml

ROOT, DEPLOY = stack.ROOT, stack.DEPLOY
sys.path.insert(0, str(ROOT / ".github/scripts"))
from project_maven import maven_command  # noqa: E402

INFRA = ("postgres", "redis", "nacos")
APPLICATIONS = (*("lucidx-" + n for n in stack.SERVICES), "frontend")
PROJECT_PREFIX = "lxdev-"


def check_project(project):
    if not re.fullmatch(r"lxdev-[a-f0-9]{12}", project):
        raise ValueError("Expected a LucidX disposable project name")
    return project


def images(tag):
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,99}", tag) or tag == "latest":
        raise ValueError("Expected a unique local build tag")
    return {"LX_" + n.removeprefix("lucidx-").upper() + "_IMAGE": f"lucidx/{n}:{tag}" for n in APPLICATIONS}


def local_config():
    items = ops_nacos.defaults()
    data = stack.redis_settings("single", "6379")
    data["spring"]["data"]["redis"]["host"] = "redis"
    items["shared-redis.yaml"] = yaml.safe_dump(data, sort_keys=False)
    return ops_nacos.validate(items)


def build(tag, revision, registry="lucidx"):
    if not re.fullmatch(r"[a-z0-9][a-z0-9.-]*(?::[0-9]{1,5})?(?:/[a-z0-9][a-z0-9._-]*)*", registry) or not re.fullmatch(
        r"[A-Za-z0-9._-]{1,120}", revision
    ):
        raise ValueError("Invalid image registry or revision")
    with runtime_lock.context() as patches:
        build_images(tag, revision, registry, patches)


def build_images(tag, revision, registry, patches):
    targets = images(tag)
    for name, dest in targets.items():
        dest = registry + "/" + dest.split("/", 1)[1]
        args = ["docker", "build", *patches, "--network=none", "--build-arg", "REVISION=" + revision, "-t", dest]
        if name == "LX_FRONTEND_IMAGE":
            path = ROOT / "lucidx-fe"
            if not (path / "dist/index.html").is_file():
                raise FileNotFoundError("Build the frontend first")
            args.extend(["-f", str(path / "Dockerfile"), str(path)])
        else:
            jar = stack.jar_path(name[3:-6].lower())
            args.extend(
                [
                    "-f",
                    str(DEPLOY / "docker/Dockerfile.service"),
                    "--build-arg",
                    "JAR_FILE=" + jar.name,
                    str(jar.parent),
                ]
            )
        subprocess.run(args, check=True, timeout=720, cwd=ROOT)


def package():
    for path in ("lucidx-parent", "lucidx-dependencies"):
        subprocess.run(
            [*maven_command(), "-B", "-ntp", "-N", "-f", f"{path}/pom.xml", "install"],
            cwd=ROOT,
            timeout=600,
            check=True,
        )
    subprocess.run(
        [*maven_command(), "-B", "-ntp", "-T", "4", "-Punit-tests", "clean", "package"],
        cwd=ROOT,
        timeout=1500,
        check=True,
    )
    npm = "npm.cmd" if os.name == "nt" else "npm"
    for command in (("ci", "--no-fund", "--no-audit"), ("run", "build")):
        subprocess.run([npm, *command], cwd=ROOT / "lucidx-fe", timeout=800, check=True)


class Sandbox:
    def __init__(self, tag, port=None):
        self.project = PROJECT_PREFIX + secrets.token_hex(6)
        self.port = port or stack.free_ports(("ui",))["ui"]
        if type(self.port) is not int or not 1024 <= self.port <= 65535:
            raise ValueError("Use an unprivileged loopback port")
        self.env = images(tag)
        for key in ("DB", "REDIS", "INTERNAL", "NACOS", "WEB", "SERVICE", "BFF", "ID_VALUE"):
            self.env["LX_LOCAL_" + key] = secrets.token_hex(24)
        for key in ("MASTER", "NACOS_SIGNING"):
            self.env["LX_LOCAL_" + key] = base64.b64encode(secrets.token_bytes(32 if key == "MASTER" else 48)).decode()
        self.env["LX_LOCAL_ID_NAME"] = "lx" + secrets.token_hex(8)
        self.env["LX_LOCAL_PORT"] = str(self.port)

    @property
    def url(self):
        return f"http://127.0.0.1:{self.port}"

    def compose(self, *args, timeout=360):
        local_engine.require()
        env = {k: v for k, v in os.environ.items() if not k.startswith(("COMPOSE_", "LX_"))}
        for key in ("LX_NACOS_IMAGE", "LX_REDIS_IMAGE", "LX_POSTGRES_IMAGE"):
            if key in os.environ:
                env[key] = os.environ[key]
        command = [
            "docker",
            "compose",
            "--project-name",
            check_project(self.project),
            "--env-file",
            str(DEPLOY / "docker/dev.env"),
            "-f",
            str(DEPLOY / "docker-compose.dev.yaml"),
        ]
        try:
            return stack.run(*command, *args, env={**env, **self.env}, timeout=timeout, cwd=ROOT)
        except subprocess.CalledProcessError as error:
            # Compose may print interpolated fields. Never repeat unfiltered stderr in CI.
            reason = error.stderr.splitlines()[-1][:280] if error.stderr else "compose failed"
            for key, value in self.env.items():
                if key.startswith("LX_LOCAL_"):
                    reason = reason.replace(value, "[redacted]")
            raise RuntimeError(f"Compose {args[0]} failed: {reason}") from None

    def cid(self, service):
        if service not in (*INFRA, *APPLICATIONS):
            raise ValueError("Invalid component")
        cid = self.compose("ps", "--all", "--quiet", service)
        if not re.fullmatch("[a-f0-9]{64}", cid):
            raise RuntimeError("Missing or ambiguous local container " + service)
        return cid

    def infrastructure(self):
        self.compose("config", "--quiet")
        print(f"Starting {self.project} on {self.url}", flush=True)
        self.compose("up", "-d", "--wait", "--wait-timeout", "200", *INFRA)

    def nacos(self, *, initialize=False):
        return ops_nacos.Client(
            "nacos", self.env["LX_LOCAL_NACOS"], "public", "LUCIDX", local=self.cid("nacos"), initialize=initialize
        )

    def configure(self):
        self.config = self.nacos(initialize=True)
        hashes = ops_nacos.bootstrap(self.config, local_config())
        print(f"Verified {len(hashes)} Nacos Data IDs", flush=True)
        return hashes

    def start(self):
        self.compose("up", "-d", "--no-build", "--wait", "--wait-timeout", "240")
        print("All 8 services healthy", flush=True)

    def down(self, purge=False):
        self.compose("down", "--timeout", "35", *(["--volumes"] if purge else []), timeout=240)


@contextmanager
def isolated(tag, port=None):
    local_engine.require()
    box = Sandbox(tag, port)
    label = f"label=com.docker.compose.project={box.project}"
    for kind in ("container", "volume", "network"):
        args = ["--all"] if kind == "container" else []
        if stack.run("docker", kind, "ls", *args, "--quiet", "--filter", label):
            raise RuntimeError("Refusing to reuse existing Compose resources")
    try:
        yield box
    finally:
        box.down(purge=True)


class Browser:
    def __init__(self, port):
        self.port = port
        self.cookies = SimpleCookie()

    def connect(self):
        return HTTPConnection("127.0.0.1", self.port, timeout=18)

    def origin(self):
        return f"http://127.0.0.1:{self.port}"

    def request(self, path, status=200, *, data=None, csrf=None, origin=None, page=False):
        headers = {"Origin": origin or self.origin()}
        if csrf:
            headers["X-CSRF-Token"] = csrf
        if self.cookies:
            headers["Cookie"] = "; ".join(c.OutputString(attrs=[]) for c in self.cookies.values())
        if data is not None:
            headers["Content-Type"] = "application/json"
        conn = self.connect()
        try:
            conn.request(
                "POST" if data is not None else "GET", path, json.dumps(data) if data is not None else None, headers
            )
            resp = conn.getresponse()
            raw = resp.read(2_097_153)
            if len(raw) > 2_097_152 or resp.status != status:
                raise RuntimeError(f"Smoke failed on {path}: expected HTTP {status}, received {resp.status}")
            for key, value in resp.getheaders():
                if key.lower() == "set-cookie":
                    self.cookies.load(value)
            if status == 200:
                if page:
                    if b'id="app"' not in raw or not resp.getheader("Content-Security-Policy"):
                        raise RuntimeError("Missing frontend or browser security headers")
                    return None
                doc = json.loads(raw)
                if doc.get("code") != 0:
                    raise RuntimeError(f"Rejected by application: {path} code={doc.get('code')}")
                return doc.get("data")
            return None
        finally:
            conn.close()


def expire_local(box, key):
    changed = stack.run("docker", "exec", box.cid("redis"), "redis-cli", "-e", "HSET", key, "accessAt", "1")
    if changed != "0":
        raise RuntimeError("Missing the existing local BFF session")


def smoke(port, password, tenant="fixture", *, expire=None):
    browser = Browser(port)
    browser.request("/", page=True)
    browser.request("/workspace", page=True)
    for path in ("/internal/status", "/actuator/health", "/metrics"):
        browser.request(path, 404)
    browser.request("/bff/auth/session", 401)
    csrf = browser.request("/bff/auth/csrf")["csrfToken"]
    login = {"tenantCode": tenant, "username": "admin", "password": password}
    browser.request("/bff/auth/login", 403, data=login)
    browser.request("/bff/auth/login", 403, data=login, csrf=csrf, origin="https://denied.example.invalid")
    current = browser.request("/bff/auth/login", data=login, csrf=csrf)
    if current["profile"]["tenantCode"] != tenant or not any(c["httponly"] for c in browser.cookies.values()):
        raise RuntimeError("Expected tenant and HttpOnly session")
    for prefix in ("/bff/api/", "/api/"):
        data = browser.request(prefix + "system/role/page?pageNum=1&pageSize=10")
        if not data["records"]:
            raise RuntimeError("Expected tenant roles through both entry paths")
    # Refresh is idempotent while the access token is fresh. Only an owned test cache can force renewal.
    prior_cookie = browser.cookies["lx_session"].value
    refreshed = browser.request("/bff/auth/refresh", data={}, csrf=current["csrfToken"])
    if refreshed["csrfToken"] != current["csrfToken"] or prior_cookie != browser.cookies["lx_session"].value:
        raise RuntimeError("Unexpected rotation of a fresh session")
    if expire:
        expire("lucidx:bff:session:v2:{" + hashlib.sha256(prior_cookie.encode()).hexdigest() + "}")
        refreshed = browser.request("/bff/auth/refresh", data={}, csrf=current["csrfToken"])
        if refreshed["csrfToken"] == current["csrfToken"] or prior_cookie == browser.cookies["lx_session"].value:
            raise RuntimeError("Expired token did not rotate CSRF and cookie")
        browser.request("/bff/auth/logout", 403, data={}, csrf=current["csrfToken"])
    browser.request("/bff/auth/logout", data={}, csrf=refreshed["csrfToken"])
    browser.request("/bff/auth/session", 401)
    print("Browser entry, isolation, cookies, CSRF, login, both proxies, refresh and logout passed", flush=True)


def close_project(project):
    box = Sandbox("cleanup")
    box.project = check_project(project)
    cid = box.cid("postgres")
    scope = stack.run("docker", "inspect", "-f", '{{index .Config.Labels "com.lucidx.scope"}}', cid)
    if scope != "quickstart":
        raise ValueError("Project does not belong to quickstart")
    box.down(purge=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("up", "verify", "down", "images"))
    parser.add_argument("--project")
    parser.add_argument("--port", type=int)
    parser.add_argument("--built-tag", help="Use previously built local images")
    parser.add_argument("--tag")
    parser.add_argument("--registry", default="lucidx")
    parser.add_argument("--revision")
    opts = parser.parse_args()
    local_engine.require()
    if opts.action == "images":
        if not opts.tag or not opts.revision:
            parser.error("Provide --tag and --revision for packaged artifacts")
        build(opts.tag, opts.revision, opts.registry)
        return
    if opts.action == "down":
        if not opts.project:
            parser.error("Name the disposable project explicitly")
        close_project(opts.project)
        return
    start = time.monotonic()
    password = (
        secrets.token_urlsafe(24) if opts.action == "verify" else getpass("Local platform administrator password: ")
    )
    if not 12 <= len(password.encode()) <= 72:
        parser.error("Use a temporary password of 12 to 72 UTF-8 bytes")
    tag = opts.built_tag or "dev-" + secrets.token_hex(8)
    if not opts.built_tag:
        package()
        build(tag, "local-" + tag)
    if opts.action == "verify":
        with isolated(tag, opts.port) as box:
            box.infrastructure()
            box.configure()
            box.start()
            stack.seed_admin(box.cid("postgres"), password)
            smoke(box.port, password, expire=lambda key: expire_local(box, key))
    else:
        box = Sandbox(tag, opts.port)
        try:
            box.infrastructure()
            box.configure()
            box.start()
            stack.run(
                "docker",
                "exec",
                "-i",
                "-e",
                "LX_DEV_ADMIN_PASSWORD",
                box.cid("postgres"),
                "psql",
                "-X",
                "-v",
                "ON_ERROR_STOP=1",
                "-U",
                "postgres",
                "-d",
                "lucidx",
                env={**os.environ, "LX_DEV_ADMIN_PASSWORD": password},
                input=(DEPLOY / "sql/dev/seed-platform-admin.sql").read_text(encoding="utf-8"),
            )
            smoke(box.port, password, "platform")
        except BaseException:
            box.down(purge=True)
            raise
        print(f"Local platform/admin ready at {box.url} (project {box.project})", flush=True)
    print(f"Quickstart {opts.action} finished in {time.monotonic() - start:.1f}s", flush=True)


if __name__ == "__main__":
    main()
