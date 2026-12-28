"""Verify a real, disposable kind rollout and PodDisruptionBudget using live business traffic."""

import argparse
import json
import secrets
import subprocess
import threading
import time
from collections import Counter
from contextlib import contextmanager
from http.client import HTTPConnection
from pathlib import Path

import promote
from kind_stack import Cluster, local_images, qs, render, require, stack
from rehearse_recovery import sql


@contextmanager
def forward(cluster, ns, port, service="frontend", remote=8088):
    command = [
        *cluster.cmd,
        "-n",
        ns,
        "port-forward",
        "--address",
        "127.0.0.1",
        "service/" + service,
        f"{port}:{remote}",
    ]
    proc = subprocess.Popen(command, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def ready():
        require(proc.poll() is None, "kubectl port forward stopped")
        conn = HTTPConnection("127.0.0.1", port, timeout=3)
        try:
            conn.request("GET", "/healthz" if service == "frontend" else "/actuator/health/readiness")
            return conn.getresponse().status == 200
        finally:
            conn.close()

    try:
        qs.stack.wait_for("loopback proxy", ready, timeout=30)
        yield
    finally:
        qs.stack.stop_process(proc)


def grouped(items):
    result = {}
    for item in items:
        result.setdefault(item["kind"], {})[item["metadata"]["name"]] = item
    return result


def complete(items, roles):
    for role in roles:
        deployment = items.get("Deployment", {}).get(role, {})
        hpa = items.get("HorizontalPodAutoscaler", {}).get(role, {}).get("status", {})
        pdb = items.get("PodDisruptionBudget", {}).get(role, {}).get("status", {})
        status = deployment.get("status", {})
        replicas = deployment.get("spec", {}).get("replicas", 0)
        metrics = hpa.get("currentMetrics", [])
        if (
            not 2 <= replicas <= render.MAX_REPLICAS
            or status.get("observedGeneration") != deployment["metadata"]["generation"]
            or status.get("updatedReplicas") != replicas
            or status.get("availableReplicas") != replicas
            or status.get("replicas") != replicas
            or status.get("terminatingReplicas", 0)
            or not metrics
            or pdb.get("disruptionsAllowed", 0) < 1
            or pdb.get("currentHealthy") != replicas
        ):
            return False
    return True


def observe(cluster, ns, roles, pg, *, target=None, removed=None, timed=False, timeout=310):
    limit = time.monotonic() + timeout
    result = {"samples": 0, "minReady": 99, "peakConnections": 0, "peakDesired": 0, "maxSystemPods": 0}
    while time.monotonic() < limit:
        by_kind = grouped(cluster.objects("-n", ns, "deployments,hpa,pdb,pods")["items"])
        pods = by_kind.get("Pod", {})
        system = by_kind["Deployment"][render.SYSTEM]
        ready = system.get("status", {}).get("readyReplicas", 0)
        desired = system["spec"]["replicas"]
        result["samples"] += 1
        result["minReady"] = min(result["minReady"], ready)
        result["peakDesired"] = max(result["peakDesired"], desired)
        system_pods = [name for name, pod in pods.items() if pod["metadata"]["labels"][render.NAME] == render.SYSTEM]
        result["maxSystemPods"] = max(result["maxSystemPods"], len(system_pods))
        current = int(
            sql(
                pg,
                "lucidx",
                """SELECT count(*) FROM pg_stat_activity
                                           WHERE datname IN ('lucidx','lxstock') AND pid<>pg_backend_pid();""",
            )
        )
        result["peakConnections"] = max(result["peakConnections"], current)
        require(desired <= render.MAX_REPLICAS and len(system_pods) <= 8 and current <= 80, "DB budget exceeded")
        if timed:
            require(ready >= 1, "No ready System replica")
        if any(s["restartCount"] >= 2 for pod in pods.values() for s in pod["status"].get("containerStatuses", [])):
            raise RuntimeError("Unexpected pod restart loop")
        if (
            complete(by_kind, roles)
            and (not removed or removed not in pods)
            and all("deletionTimestamp" not in p["metadata"] for p in pods.values())
        ):
            if not target or all(pods[n]["spec"]["containers"][0]["image"] == target for n in system_pods):
                result["hpa"] = {
                    k: obj["status"]["currentReplicas"] for k, obj in by_kind["HorizontalPodAutoscaler"].items()
                }
                result["pdb"] = {
                    k: obj["status"]["disruptionsAllowed"] for k, obj in by_kind["PodDisruptionBudget"].items()
                }
                result["nodes"] = len({pods[k]["spec"]["nodeName"] for k in system_pods})
                require(result["nodes"] >= 2, "System was not spread across worker nodes")
                return result
        time.sleep(1.6)
    raise RuntimeError("Timed out waiting for healthy replicas, live HPA metrics and restored PDB")


def probe_policy(cluster, ns):
    def request(role):
        cmd = [
            "-n",
            ns,
            "exec",
            "deployment/frontend",
            "--",
            "wget",
            "-T",
            "3",
            "-O",
            "-",
            f"http://{role}:{render.PORTS[role]}/actuator/health",
        ]
        return subprocess.run([*cluster.cmd, *cmd], capture_output=True, timeout=15)

    allowed = request(render.BFF)
    require(allowed.returncode == 0 and json.loads(allowed.stdout)["status"] == "UP", "Allowed BFF route failed")
    denied = request(render.SYSTEM)
    require(
        denied.returncode and any(x in denied.stderr.lower() for x in (b"timed out", b"unreachable", b"refused")),
        "Expected NetworkPolicy to deny frontend to System",
    )
    print("Verified allowed frontend to BFF and denied frontend to System", flush=True)


def evict(cluster, ns):
    candidates = sorted(
        x["metadata"]["name"]
        for x in cluster.objects("-n", ns, "pods", "-l", render.NAME + "=" + render.SYSTEM)["items"]
    )
    require(len(candidates) >= 2, "Need a redundant system")

    def eviction(name, dry=False):
        path = f"/api/v1/namespaces/{ns}/pods/{name}/eviction" + ("?dryRun=All" if dry else "")
        request = {"apiVersion": "policy/v1", "kind": "Eviction", "metadata": {"name": name, "namespace": ns}}
        return cluster.k("create", "--raw", path, "-f", "-", data=json.dumps(request).encode())

    eviction(candidates[0])
    try:
        eviction(candidates[1], dry=True)
    except subprocess.CalledProcessError as error:
        require(b"disruption budget" in error.stderr.lower(), "Second dry eviction failed for an unexpected reason")
        print("PDB accepted one eviction and refused a second concurrent dry eviction", flush=True)
    else:
        raise RuntimeError("PDB allowed simultaneous evictions")
    return candidates[0]


class Traffic:
    def __init__(self, port, password):
        self.count = 0
        self.errors = Counter()
        self.halt = threading.Event()
        self.client = qs.Browser(port)
        token = self.client.request("/bff/auth/csrf")["csrfToken"]
        profile = self.client.request(
            "/bff/auth/login", csrf=token, data={"tenantCode": "fixture", "username": "admin", "password": password}
        )
        require(profile["profile"]["tenantCode"] == "fixture", "Wrong tenant")
        self.csrf = profile["csrfToken"]
        self.worker = threading.Thread(target=self.loop, name="kind-tenant-check", daemon=True)

    def loop(self):
        while not self.halt.is_set():
            self.count += 1
            try:
                data = self.client.request("/api/system/role/page?pageNum=1&pageSize=10")
                require(data.get("records"), "No tenant roles")
            except Exception as error:
                label = type(error).__name__
                if isinstance(error, RuntimeError) and str(error).startswith(
                    ("Smoke failed", "Rejected by application")
                ):
                    label = str(error)[:130]
                self.errors[label] += 1
            self.halt.wait(0.5)

    def __enter__(self):
        self.worker.start()
        return self

    def __exit__(self, *args):
        self.halt.set()
        self.worker.join(timeout=22)
        require(not self.worker.is_alive(), "Request worker did not stop")
        print("Continuous tenant reads", self.count, "errors", dict(self.errors), flush=True)
        if not args[0]:
            self.client.request("/bff/auth/logout", data={}, csrf=self.csrf)
            require(self.count > 0 and not self.errors, "A tenant read failed during the exercise")


def rejection_drill(cluster, ns, box, password, images, alternate):
    """Use the same promotion code as CI. Inject one failed release decision on the isolated cohort."""
    context = argparse.Namespace(kubeconfig=cluster.config, context="kind-" + cluster.name)
    site = promote.Deployment(context, ns)
    baseline = images[render.SYSTEM]
    checked = []

    def probe():
        checked.append(site.current(render.SYSTEM))
        qs.smoke(box.port, password)
        if len(checked) == 1:
            raise RuntimeError("Intentional local canary rejection")

    with Traffic(box.port, password) as traffic:
        try:
            promote.upgrade(site, {**images, render.SYSTEM: alternate}, probe)
        except promote.RolledBack:
            require(checked == [alternate, baseline], "Rejection did not restore the expected image")
        else:
            raise RuntimeError("An intentionally rejected release advanced")
    print("Rejected canary and verified automatic recovery", flush=True)
    return {
        "rejected": checked[0],
        "recovered": checked[1],
        "probes": len(checked),
        "reads": traffic.count,
        "errors": sum(traffic.errors.values()),
    }


def scale_drill(cluster, ns, pg, images, port, password):
    """Exercise the real controller with a temporary CPU target in this private namespace only."""
    role = render.SYSTEM
    path = "/spec/metrics/0/resource/target/averageUtilization"

    def set_target(old, new):
        patch = [{"op": "test", "path": path, "value": old}, {"op": "replace", "path": path, "value": new}]
        cluster.k("-n", ns, "patch", "hpa", role, "--type=json", "-p", json.dumps(patch))

    with Traffic(port, password) as traffic:
        set_target(70, 1)
        try:

            def scaled():
                doc = cluster.objects("-n", ns, "hpa", role)
                require(doc["spec"]["maxReplicas"] == render.MAX_REPLICAS, "Unexpected HPA limit")
                return doc["status"].get("desiredReplicas") == render.MAX_REPLICAS

            qs.stack.wait_for("HPA scale to maximum", scaled, timeout=135)
            result = observe(cluster, ns, images, pg, timed=True)
            require(result["hpa"][role] == render.MAX_REPLICAS, "Scale-out did not reach its cap")
        finally:
            set_target(1, 70)
    result.update(reads=traffic.count, errors=sum(traffic.errors.values()), stimulusCpuPercent=1, restoredCpuPercent=70)
    print("HPA reached maximum and the configured target was restored", result, flush=True)
    return result


def exercise(cluster, tag, alternate_tag, stock):
    alternate = local_images(cluster, alternate_tag, system_only=True)[render.SYSTEM]
    with stack(cluster, tag, stock=stock) as (ns, box, resources, images):
        baseline = images[render.SYSTEM]
        require(baseline != alternate, "An actual change in image digest is required")
        pg = box.cid("postgres")
        initial = observe(cluster, ns, images, pg)
        print("Initial rollout healthy", initial, flush=True)
        probe_policy(cluster, ns)
        password = secrets.token_urlsafe(25)
        qs.stack.seed_admin(pg, password)
        result = {
            "scope": "kind-local",
            "resources": len(resources),
            "images": images,
            "alternate": alternate,
            "network": {"frontendToBff": "allowed", "frontendToSystem": "denied"},
            "initial": initial,
        }
        with forward(cluster, ns, box.port):
            qs.smoke(box.port, password, expire=lambda key: qs.expire_local(box, key))
            with Traffic(box.port, password) as traffic:
                for key, image in (("rolling", alternate), ("rollback", baseline)):
                    args = ["-n", ns, "set", "image", "deployment/" + render.SYSTEM, render.SYSTEM + "=" + image]
                    cluster.k(*args)
                    result[key] = observe(cluster, ns, images, pg, target=image, timed=True)
                    print(key, result[key], "reads", traffic.count, "errors", sum(traffic.errors.values()), flush=True)
                removed = evict(cluster, ns)
                result["eviction"] = observe(cluster, ns, images, pg, target=baseline, timed=True, removed=removed)
                print("Eviction and recovery", result["eviction"], flush=True)
                # Ordinary Pod deletion does not use the eviction API. The PDB alone cannot prevent this failure.
                other = cluster.objects("-n", ns, "pods", "-l", render.NAME + "=" + render.SYSTEM)["items"][0]
                removed = other["metadata"]["name"]
                cluster.k("-n", ns, "delete", "pod", removed, "--wait=false")
                result["podLoss"] = observe(cluster, ns, images, pg, target=baseline, timed=True, removed=removed)
                print("Single Pod replacement", result["podLoss"], flush=True)
            result["reads"] = {"count": traffic.count, "errors": sum(traffic.errors.values())}
            qs.smoke(box.port, password)
            result["canary"] = rejection_drill(cluster, ns, box, password, images, alternate)
            result["scale"] = scale_drill(cluster, ns, pg, images, box.port, password)
        return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--name", required=True)
    parser.add_argument("--kubeconfig", required=True, type=Path)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--alternate-tag", required=True)
    parser.add_argument("--stock", action="store_true")
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    if args.report.exists():
        parser.error("Select a new report path")
    result = exercise(Cluster(args.name, args.kubeconfig), args.tag, args.alternate_tag, args.stock)
    with args.report.open("x", encoding="utf-8", newline="\n") as output:
        json.dump(result, output, sort_keys=True, indent=2)
        output.write("\n")
    print("Kind acceptance verified", flush=True)


if __name__ == "__main__":
    main()
