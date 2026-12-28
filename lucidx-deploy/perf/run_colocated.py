"""Paired experiment without Docker Desktop port forwarding. All peers share a fresh loopback."""

import argparse
import json
import math
import os
import re
import secrets
import subprocess
import time
from contextlib import ExitStack
from datetime import datetime, timezone
from pathlib import Path

import local_engine
import run_load as load
import run_local_stack as stack

CONTROL = "73be167ba91a566e4351e048ff4f6ae9a8405bd2"
ORIGINAL = stack.ROOT / "docs/implementation/benchmarks/pre-optimization.json"
ORIGINAL_SHA256 = "7aebe330bf880888239791c80c63ea5695dcee148f104ee913997663e29b7142"
WAL_METHODS = ("fdatasync", "open_datasync", "fsync")
LEGACY = stack.ROOT / ".tmp/compare-s0"
PORTS = {"system": 8082, "auth": 8081, "gateway": 8080, "bff": 8083, "frontend": 3001}
IMAGES = {
    "postgres": "postgres:16-alpine",
    "redis": "redis:7.4-alpine",
    "jdk": "eclipse-temurin:21.0.10_7-jdk",
    "k6": "grafana/k6:2.4.0",
}
RESTRICTED = ("--cap-drop=ALL", "--security-opt=no-new-privileges", "--workdir=/tmp")


def duration(mode, seconds):
    fixed = {"reference": 120, "mixed": 120, "rate": 60, "soak": 1800}
    if mode not in fixed:
        raise ValueError("Unknown load mode")
    if seconds is None:
        return fixed[mode]
    if type(seconds) is not int or not fixed[mode] <= seconds <= (7200 if mode == "soak" else fixed[mode]):
        raise ValueError("Use the recorded workload duration, with at least 1800 seconds for soak")
    return seconds


def confirm_durability(method, raw):
    if method not in WAL_METHODS or raw.splitlines() != ["on", "on", method]:
        raise ValueError("Synchronous commits, fsync and the selected WAL method must be active")
    return {"fsync": "on", "synchronous_commit": "on", "wal_sync_method": method}


def commit_settings(grouped, raw):
    expected = ("372", "1") if grouped else ("0", "5")
    if tuple(raw.splitlines()) != expected:
        raise ValueError("Unexpected group commit settings")
    return expected


def reference_errors(report, *, historical=False):
    errors = []
    if report.get("exit") != 0:
        errors.append("k6 did not complete successfully")
    for key in ("failureRate", "httpFailureRate"):
        if historical and key == "httpFailureRate" and key not in report:
            # The pinned Windows file records business failures and the k6 threshold exit only.
            continue
        value = report.get(key)
        if type(value) not in (float, int) or not math.isfinite(value) or not 0 <= value <= 1:
            raise ValueError("Invalid error rate")
        if value >= 0.001:
            errors.append(f"{key} is at least 0.1%")
    for scenario in load.SCENARIOS:
        values = report["scenarios"][scenario]
        if type(values.get("count")) is not int or values["count"] < 1:
            raise ValueError("Empty scenario")
        for key in ("p(95)", "p(99)"):
            value = values.get(key)
            if type(value) not in (float, int) or not math.isfinite(value) or value <= 0:
                raise ValueError("Invalid measurement")
    return errors


def regressions(original, matched, now):
    if (
        now.get("role") != "candidate"
        or now.get("commit") == CONTROL
        or now.get("mode") not in ("mixed", "soak")
        or now.get("vus") != 5
        or not now.get("inputs")
        or not now.get("runtime")
        or not now.get("k6")
    ):
        raise ValueError("Expected the candidate with 5 VUs and identified inputs")
    if now.get("seconds") is None:
        raise ValueError("Missing candidate duration")
    duration(now["mode"], now["seconds"])
    reference_errors(now)  # Validate numeric input. load.compare reports candidate threshold violations.
    if (
        matched.get("role") != "reference"
        or matched.get("commit") != CONTROL
        or matched.get("runtime") != now["runtime"]
        or matched.get("k6") != now["k6"]
    ):
        raise ValueError("Expected the reference commit on the same runtime")
    settings = now.get("postgres", {})
    method = settings.get("wal_sync_method")
    if (
        method not in WAL_METHODS
        or settings != matched.get("postgres")
        or settings.get("fsync") != "on"
        or settings.get("synchronous_commit") != "on"
    ):
        raise ValueError("Expected matching synchronous PostgreSQL settings")
    failures = []
    for label, ref in (("original", original), ("matched", matched)):
        if (
            ref.get("mode") != "mixed"
            or ref.get("vus") != 5
            or ref.get("seconds") != 120
            or ref.get("failures") != []
            or ref.get("exit") != 0
            or ref.get("inputs") != now["inputs"]
        ):
            raise ValueError(f"Incompatible {label} baseline")
        if reference_errors(ref, historical=label == "original" and ref.get("commit") == CONTROL):
            raise ValueError(f"Invalid {label} baseline error rate")
        failures.extend(f"{label} {item}" for item in load.compare(ref, now))
    return failures


def network(cid):
    if cid is None:
        return "none"
    if not re.fullmatch("[0-9a-f]{64}", cid):
        raise ValueError("Expected the ID of a newly created local container")
    return "container:" + cid


def credentials():
    return {key: secrets.token_urlsafe(32) for key in ("postgres", "internal", "client", "admin")}


def verify_pool(samples, pool):
    if not samples or any(point["metrics"]["system"]["hikaricp_connections_max"] != pool for point in samples):
        return ["Missing or unexpected effective System pool capacity"]
    return []


def service_settings(name, root, keys, pool=10):
    if name not in stack.SERVICES:
        raise ValueError("Unknown service")
    if pool not in (10, 18):
        raise ValueError("Unknown local pool budget")
    env = stack.service_environment(name, PORTS, "5432", "6379", keys["postgres"], keys["internal"], keys["client"])
    allowed = (
        "SPRING_",
        "INTERNAL_",
        "NACOS_",
        "BFF_",
        "AUTH_",
        "JWT_",
        "DB_",
        "AUDIT_",
        "GATEWAY_",
        "REDIS_",
        "LUCIDX_",
    )
    result = {key: value for key, value in env.items() if key.startswith(allowed)}
    if name == "system":
        result["DB_POOL_MAX"] = str(pool)
    cfg = json.loads(result["SPRING_APPLICATION_JSON"])
    imports = ("application-common", "shared-db" if name == "system" else "shared-redis", "lucidx-" + name)
    files = [root / "lucidx-deploy/nacos/config" / (item + ".yaml") for item in imports]
    cfg["spring.config.additional-location"] = ",".join("file:/tmp/" + p.name for p in files)
    result["SPRING_APPLICATION_JSON"] = json.dumps(cfg)
    return result, files


def reference_sources():
    # Build from a separate git archive. Detect stale, missing and additional main sources.
    entries = stack.run("git", "-c", "core.quotePath=false", "ls-tree", "-r", CONTROL, cwd=stack.ROOT)
    expected = {}
    for entry in entries.splitlines():
        header, path = entry.split("\t", 1)
        if "/src/main/" in path or path.endswith("pom.xml") or path.startswith("lucidx-deploy/nacos/config/"):
            expected[path] = header.split()[-1]
    if not LEGACY.is_dir() or not expected:
        raise ValueError("Extract and build the fixed reference archive first")
    for path in LEGACY.rglob("*"):
        relative = path.relative_to(LEGACY).as_posix()
        if "target" in path.parts or not path.is_file():
            continue
        if ("/src/main/" in relative or relative.endswith("pom.xml")) and relative not in expected:
            raise ValueError("Unexpected sources in reference tree")
    actual = stack.run(
        "git",
        "hash-object",
        "--no-filters",
        "--stdin-paths",
        input="\n".join((LEGACY / item).as_posix() for item in expected) + "\n",
        cwd=LEGACY,
    )
    if actual.splitlines() != list(expected.values()):
        raise ValueError("Reference source content differs from the fixed commit")


def create(cleanup, image, pg=None, *, env=None, options=(), args=(), files=()):
    values = env or {}
    flags = [arg for key in values for arg in ("--env", key)]
    cid = stack.run(
        "docker", "create", "--network", network(pg), *options, *flags, image, *args, env={**os.environ, **values}
    )
    network(cid)
    cleanup.callback(stack.run, "docker", "rm", "-f", "-v", cid)
    for path, destination in files:
        stack.run("docker", "cp", str(path), f"{cid}:/tmp/{destination}")
    return cid


def databases(cleanup, runtime, keys, method, grouped):
    if method not in WAL_METHODS:
        raise ValueError("Invalid WAL method")
    options = ("-c", "commit_delay=372", "-c", "commit_siblings=1") if grouped else ()
    pg = create(
        cleanup,
        runtime["postgres"],
        env={"POSTGRES_PASSWORD": keys["postgres"], "POSTGRES_DB": "lucidx"},
        args=("postgres", "-c", f"wal_sync_method={method}", *options),
    )
    stack.run("docker", "start", pg)
    redis = create(
        cleanup,
        runtime["redis"],
        pg,
        args=(
            "redis-server",
            "--bind",
            "127.0.0.1",
            "--cluster-enabled",
            "yes",
            "--cluster-announce-ip",
            "127.0.0.1",
            "--cluster-announce-port",
            "6379",
            "--appendonly",
            "yes",
        ),
    )
    stack.run("docker", "start", redis)

    def cli(*args):
        return stack.run("docker", "exec", redis, "redis-cli", "-e", *args)

    stack.wait_for(
        "PostgreSQL",
        lambda: (
            "accepting connections"
            in stack.run("docker", "exec", pg, "pg_isready", "-h", stack.LOOPBACK, "-U", "postgres", "-d", "lucidx")
        ),
    )
    stack.wait_for("Redis", lambda: cli("PING") == "PONG")
    cli("CLUSTER", "ADDSLOTSRANGE", "0", "16383")
    stack.wait_for("Redis Cluster", lambda: "cluster_state:ok" in cli("CLUSTER", "INFO"))
    return pg, redis


def ready(name, cid):
    if stack.run("docker", "inspect", "-f", "{{.State.Running}}", cid) != "true":
        raise RuntimeError(f"{name} exited during startup")
    status = stack.run(
        "docker",
        "exec",
        cid,
        "curl",
        "--noproxy",
        "*",
        "-fsS",
        "--max-time",
        "5",
        load.validate_target(PORTS[name]) + "/actuator/health",
    )
    return json.loads(status)["status"] == "UP"


def start_services(cleanup, pg, report, keys, reference):
    root = LEGACY if reference else stack.ROOT
    processes, listeners = {}, {}
    for index, name in enumerate(stack.SERVICES):
        jar = root / stack.jar_path(name).relative_to(stack.ROOT)
        report["jars"][name] = load.fingerprint(jar)
        env, files = service_settings(name, root, keys, report["poolMax"])
        report["config"].update({p.name: load.fingerprint(p) for p in files})
        if report["mode"] == "rate" and name == "gateway":
            cfg = json.loads(env["SPRING_APPLICATION_JSON"])
            cfg.update(load.rate_override()[name])
            env["SPRING_APPLICATION_JSON"] = json.dumps(cfg)
        port, token = 9401 + index, secrets.token_urlsafe(32)
        if not reference:
            env.update(LUCIDX_METRICS_ENABLED="true", LUCIDX_METRICS_PORT=str(port), LUCIDX_METRICS_TOKEN=token)
        cid = create(
            cleanup,
            report["runtime"]["jdk"],
            pg,
            env=env,
            options=(*RESTRICTED, "--user=65534:65534", "--entrypoint=java"),
            args=("-XX:ActiveProcessorCount=2", "-Xmx512m", "-Dfile.encoding=UTF-8", "-jar", "/tmp/service.jar"),
            files=[(jar, "service.jar"), *((p, p.name) for p in files)],
        )
        listeners[name] = (cid, port, token) if not reference else None
        processes[name] = cid
        stack.run("docker", "start", cid)
    for name, cid in processes.items():
        stack.wait_for(name, lambda: ready(name, cid), 150)
        print(f"{name} UP on isolated loopback", flush=True)
    return processes, listeners


def jvm(cid):
    def info(task):
        return stack.run("docker", "exec", cid, "jcmd", "1", task, timeout=15)

    return load.point_stats(info("GC.heap_info"), info("Thread.print"))


def metrics(name, listener):
    if listener is None:
        return {}  # Only the pre-metrics reference uses this path.
    cid, port, token = listener
    response = stack.run(
        "docker",
        "exec",
        "-i",
        cid,
        "curl",
        "--noproxy",
        "*",
        "-fsS",
        "--max-time",
        "5",
        "--max-filesize",
        "1048576",
        "--header",
        "@-",
        load.validate_target(port) + "/metrics",
        input=f"Authorization: Bearer {token}\n",
        timeout=10,
    )
    return load.scrape_values(name, response)


def exercise(cleanup, logs, report, pg, redis, admin, processes, listeners):
    env = {
        "LX_BFF": load.validate_target(PORTS["bff"]),
        "LX_EPHEMERAL_PASSWORD": admin,
        "LX_MODE": report["mode"],
        "LX_SECONDS": str(report["seconds"]),
        "LX_VUS": str(report["vus"]),
    }
    driver = create(
        cleanup,
        report["runtime"]["k6"],
        pg,
        env=env,
        options=(*RESTRICTED, "--user=12345"),
        args=("run", "--quiet", "--no-usage-report", "--address", "", "/tmp/platform.js"),
        files=[(load.HERE / "platform.js", "platform.js")],
    )
    start = time.monotonic()

    def take_sample():
        return load.sample(processes, pg, redis, start, listeners, jvm=jvm, read_metrics=metrics)

    points = report["samples"]
    points.append(take_sample())
    stack.run("docker", "start", driver)
    with subprocess.Popen(["docker", "wait", driver], stdout=subprocess.PIPE, text=True) as wait:
        try:
            while True:
                try:
                    code = wait.wait(30)
                    if code:
                        raise RuntimeError("Unable to observe k6")
                    report["exit"] = int(wait.stdout.read().strip())
                    break
                except subprocess.TimeoutExpired:
                    points.append(take_sample())
                    system = points[-1]["metrics"]["system"]
                    print(
                        f"Sample {len(points)} after {points[-1]['elapsed']}s, "
                        f"System pending={system.get('lucidx_audit_pending')}, "
                        f"confirmed={system.get('lucidx_audit_confirmed_total')}, "
                        f"DB waiters={system.get('hikaricp_connections_pending')}",
                        flush=True,
                    )
                    if time.monotonic() - start > report["seconds"] + 120:
                        raise TimeoutError("Load time budget exhausted")
        finally:
            stack.stop_process(wait)
    points.append(take_sample())
    stack.run("docker", "cp", f"{driver}:/tmp/metrics.json", str(logs / "metrics.json"))
    return json.loads((logs / "metrics.json").read_text(encoding="utf-8"))


def execute(mode, seconds, paired, method="fdatasync", pool=10, grouped=False):
    local_engine.require()
    reference = mode == "reference"
    if reference:
        if pool != 10:
            raise ValueError("Control uses the fixed Hikari default")
        reference_sources()
    logs = stack.ROOT / ".tmp/local-stack" / secrets.token_hex(5)
    logs.mkdir(parents=True)
    print(f"Local logs: {logs}", flush=True)
    runtime = {name: stack.run("docker", "image", "inspect", "-f", "{{.Id}}", image) for name, image in IMAGES.items()}
    report = {
        "commit": CONTROL if reference else stack.run("git", "rev-parse", "HEAD", cwd=stack.ROOT),
        "dirty": not reference and bool(stack.run("git", "status", "--porcelain", cwd=stack.ROOT)),
        "role": "reference" if reference else "candidate",
        "runtime": runtime,
        "k6": stack.run("docker", "run", "--rm", "--network=none", runtime["k6"], "version"),
        "mode": "mixed" if reference else mode,
        "vus": 1 if mode == "rate" else 5,
        "seconds": seconds,
        "inputs": {p: load.fingerprint(load.HERE / p) for p in ("platform.js", "fixtures.sql")},
        "jars": {},
        "config": {},
        "poolMax": pool,
        "samples": [],
        "failures": [],
        "driverSha256": load.fingerprint(Path(__file__)),
    }
    if paired:
        if load.fingerprint(ORIGINAL) != ORIGINAL_SHA256:
            raise ValueError("The archived original baseline changed")
        baseline = json.loads(ORIGINAL.read_text(encoding="utf-8"))
        matched = json.loads(paired.read_text(encoding="utf-8"))
        report["baselineSha256"] = {"original": load.fingerprint(ORIGINAL), "matched": load.fingerprint(paired)}
    failures = report["failures"]
    keys = credentials()
    with ExitStack() as cleanup:
        pg, redis = databases(cleanup, runtime, keys, method, grouped)
        report["postgres"] = confirm_durability(
            method, load.pg_sql(pg, "SHOW fsync; SHOW synchronous_commit; SHOW wal_sync_method;")
        )
        delay, siblings = commit_settings(grouped, load.pg_sql(pg, "SHOW commit_delay; SHOW commit_siblings;"))
        report["postgres"].update(commit_delay=delay, commit_siblings=siblings)
        if paired and report["postgres"] != matched.get("postgres"):
            raise ValueError("Reference and candidate must use the same database settings")
        processes, listeners = start_services(cleanup, pg, report, keys, reference)
        stack.seed_admin(pg, keys["admin"])
        load.pg_sql(pg, (load.HERE / "fixtures.sql").read_text(encoding="utf-8"))
        print("Dataset committed. Starting isolated k6 run.", flush=True)
        summary = exercise(cleanup, logs, report, pg, redis, keys["admin"], processes, listeners)
        if report["exit"] and not reference:
            failures.append(f"k6 exit {report['exit']}")
        if mode == "rate":
            report["counts"] = {
                key: summary["metrics"][key]["values"]["count"] for key in ("rate_limited", "rate_accepted")
            }
            failures.extend(load.verify_rate(report["counts"]))
        else:
            report.update(load.measurements(summary))
            if reference:
                failures.extend(reference_errors(report))
            else:
                report["auditDrain"], errors = load.drain_audit(
                    pg, listeners, report["scenarios"], read_metrics=metrics
                )
                failures.extend(errors)
                failures.extend(regressions(baseline, matched, report))
        if not reference:
            failures.extend(verify_pool(report["samples"], pool))
        if mode == "soak":
            failures.extend(load.verify_soak(report["samples"]))
            failures.extend(load.verify_resources(report["samples"]))
        for name, cid in processes.items():
            state = json.loads(stack.run("docker", "inspect", "-f", "{{json .State}}", cid))
            output = subprocess.run(
                ["docker", "logs", cid], check=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=30
            ).stdout
            if not state["Running"] or state["OOMKilled"] or b"OutOfMemoryError" in output:
                failures.append(f"{name} exited or OOM")
    report["utc"] = datetime.now(timezone.utc).isoformat()
    output = logs / "report.json"
    output.write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(f"Evidence: {output}")
    print(json.dumps({key: value for key, value in report.items() if key != "samples"}))
    return int(bool(failures))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("reference", "mixed", "rate", "soak"))
    parser.add_argument("--paired", type=Path)
    parser.add_argument("--seconds", type=int)
    parser.add_argument(
        "--group-commit", action="store_true", help="Test 372us and one concurrent sibling on the local scratch volume"
    )
    parser.add_argument("--pool", type=int, choices=(10, 18), default=10)
    parser.add_argument("--wal-sync-method", choices=WAL_METHODS, default="fdatasync")
    args = parser.parse_args()
    if (args.mode in ("mixed", "soak")) != bool(args.paired):
        parser.error("Supply --paired with the reference report only for mixed and soak")
    raise SystemExit(
        execute(
            args.mode,
            duration(args.mode, args.seconds),
            args.paired,
            args.wal_sync_method,
            args.pool,
            args.group_commit,
        )
    )
