"""Promote immutable images on an already provisioned site. Configuration and schema have separate runbooks."""

import argparse
import json
import os
import re
import subprocess
import time
from http.client import HTTPSConnection
from pathlib import Path
from urllib.parse import urlsplit

import render
import yaml
from cloud import image
from quickstart import Browser

ORDER = (render.SYSTEM, render.STOCK, render.AUTH, render.GATEWAY, render.BFF, render.WEB)


class RolledBack(RuntimeError):
    """The release failed and the previous rollout was positively verified."""


def origin(value):
    uri = urlsplit(value)
    if (
        uri.scheme != "https"
        or not uri.hostname
        or uri.username
        or uri.password
        or uri.port == 0
        or not re.fullmatch(r"https://[a-zA-Z0-9.-]+(?::[0-9]+)?", value)
    ):
        raise ValueError("Use a protected, site-specific HTTPS origin")
    return uri


class SiteBrowser(Browser):
    def __init__(self, url):
        self.url = url
        self.endpoint = origin(url)
        super().__init__(self.endpoint.port or 443)

    def connect(self):
        return HTTPSConnection(self.endpoint.hostname, self.port, timeout=18)

    def origin(self):
        return self.url


def smoke(url):
    browser = SiteBrowser(url)
    browser.request("/", page=True)
    browser.request("/bff/auth/session", 401)
    browser.request("/internal/status", 404)
    token = browser.request("/bff/auth/csrf")["csrfToken"]
    login = {
        "tenantCode": os.environ["LX_PROBE_TENANT"],
        "username": os.environ["LX_PROBE_USER"],
        "password": os.environ["LX_PROBE_PASSWORD"],
    }
    browser.request("/bff/auth/login", 403, data=login)
    session = browser.request("/bff/auth/login", csrf=token, data=login)
    try:
        if session["profile"]["tenantCode"] != login["tenantCode"]:
            raise RuntimeError("Probe reached the wrong tenant")
        cookie = browser.cookies["__Host-lx_session"]
        if not cookie["secure"] or not cookie["httponly"] or cookie["path"] != "/" or cookie["domain"]:
            raise RuntimeError("Invalid production session cookie")
        if not browser.request("/api/system/role/page?pageNum=1&pageSize=1")["records"]:
            raise RuntimeError("Expected access to the read-only probe fixture")
    finally:
        browser.request("/bff/auth/logout", data={}, csrf=session["csrfToken"])
    browser.request("/bff/auth/session", 401)


class Deployment:
    def __init__(self, args, namespace):
        self.cmd = [
            "kubectl",
            "--kubeconfig",
            str(args.kubeconfig.resolve()),
            "--context",
            args.context,
            "-n",
            namespace,
        ]

    def k(self, *args):
        return subprocess.run([*self.cmd, *args], timeout=520, check=True, capture_output=True).stdout

    def current(self, role):
        body = json.loads(self.k("get", "deployment", role, "-o", "json"))
        (container,) = body["spec"]["template"]["spec"]["containers"]
        if container["name"] != role:
            raise RuntimeError("Deployment container does not match its role")
        return container["image"]

    def change(self, role, source, target):
        base = "/spec/template/spec/containers/0"
        ops = [
            {"op": "test", "path": base + "/name", "value": role},
            {"op": "test", "path": base + "/image", "value": source},
            {"op": "replace", "path": base + "/image", "value": target},
        ]
        self.k("patch", "deployment", role, "--type=json", "-p", json.dumps(ops))

    def ready(self, role):
        self.k("rollout", "status", "deployment/" + role, "--timeout=480s")
        deadline = time.monotonic() + 150
        while time.monotonic() < deadline:
            items = json.loads(self.k("get", f"deployment/{role}", f"hpa/{role}", f"pdb/{role}", "-o", "json"))
            by_kind = {v["kind"]: v for v in items["items"]}
            deployment = by_kind["Deployment"]
            autoscaler = by_kind["HorizontalPodAutoscaler"]
            budget = by_kind["PodDisruptionBudget"]
            status = deployment["status"]
            if (
                autoscaler["spec"]["maxReplicas"] != render.MAX_REPLICAS
                or autoscaler["spec"]["minReplicas"] != 2
                or budget["spec"].get("maxUnavailable") != 1
            ):
                raise RuntimeError("Replica bounds changed, check the database budget")
            if (
                status.get("availableReplicas", 0) == deployment["spec"]["replicas"] >= 2
                and status.get("updatedReplicas") == deployment["spec"]["replicas"]
                and not status.get("terminatingReplicas", 0)
                and budget["status"].get("disruptionsAllowed", 0) >= 1
                and autoscaler["status"].get("currentMetrics")
            ):
                return
            time.sleep(3)
        raise RuntimeError("Replica, metrics or disruption budget did not recover")


def upgrade(site, images, probe):
    if set(images) not in (set(render.PORTS), set(render.cloud.ROLES)):
        raise ValueError("Unexpected release roles")
    roles = [k for k in ORDER if k in images]
    before = {k: site.current(k) for k in roles}
    for ref in (*images.values(), *before.values()):
        image(ref)
    attempted = []
    try:
        for role in roles:
            if before[role] == images[role]:
                continue
            attempted.append(role)
            site.change(role, before[role], images[role])
            site.ready(role)
        if any(site.current(role) != images[role] for role in roles):
            raise RuntimeError("Another rollout intervened")
        probe()
    except Exception as error:
        unresolved = []
        for role in reversed(attempted):
            try:
                if site.current(role) != before[role]:
                    site.change(role, images[role], before[role])
                site.ready(role)
            except Exception:
                unresolved.append(role)
        if unresolved:
            raise RuntimeError("Stop and perform manual reconciliation for " + ", ".join(unresolved)) from error
        if any(site.current(role) != before[role] for role in roles):
            raise RuntimeError("Rollback drift requires manual reconciliation") from error
        try:
            probe()
        except Exception as recovery:
            raise RuntimeError("Previous service failed verification, manual recovery required") from recovery
        raise RolledBack("Rejected release, previous images and tenant flow verified") from error
    return before


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kubeconfig", required=True, type=Path)
    parser.add_argument("--context", required=True)
    parser.add_argument("--site", required=True, type=Path)
    parser.add_argument("--images", required=True, type=Path)
    parser.add_argument("--tier", required=True, choices=("staging", "canary", "production"))
    parser.add_argument("--report", required=True, type=Path)
    args = parser.parse_args()
    if args.report.exists():
        parser.error("Use a new evidence file")
    settings = yaml.safe_load(args.site.read_text(encoding="utf-8"))
    images = json.loads(args.images.read_text(encoding="utf-8"))
    namespace = settings["namespace"]
    if not namespace.endswith("-" + args.tier):
        parser.error("Deployment tier must match its isolated namespace")
    expected = render.render(settings, images)
    url = os.environ["LX_PROBE_ORIGIN"]
    origin(url)
    for key in ("LX_PROBE_TENANT", "LX_PROBE_USER", "LX_PROBE_PASSWORD"):
        if not os.environ.get(key):
            parser.error("A protected synthetic probe identity is required")
    site = Deployment(args, namespace)
    # First installations and changes in config references or connection budgets need a reviewed site update.
    for manifest in expected:
        if manifest["kind"] != "Deployment":
            continue
        role = manifest["metadata"]["name"]
        site.ready(role)
        current = json.loads(site.k("get", "deployment", role, "-o", "json"))
        before = current["spec"]["template"]["spec"]
        after = manifest["spec"]["template"]["spec"]
        if before["containers"][0].get("env", []) != after["containers"][0].get("env", []):
            raise RuntimeError("Environment or budget drift, follow the configuration runbook first")
        for volume in after["volumes"]:
            if "secret" in volume and volume not in before["volumes"]:
                raise RuntimeError("Secret revision drift")
    smoke(url)
    previous = upgrade(site, images, lambda: smoke(url))
    with args.report.open("x", encoding="utf-8") as handle:
        json.dump(
            {"tier": args.tier, "previous": previous, "deployed": images, "smoke": "passed"},
            handle,
            indent=2,
            sort_keys=True,
        )
    print(args.tier, "deployment and authorized tenant smoke passed")


if __name__ == "__main__":
    main()
