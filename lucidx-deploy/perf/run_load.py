"""Collect reproducible local k6 evidence. The runner never accepts a remote endpoint."""

import argparse
import hashlib
import json
import math
import os
import re
import shutil
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from http.client import HTTPConnection
from pathlib import Path
from statistics import median

import yaml

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "scripts"))
from run_local_stack import CONFIG, ROOT, SERVICES, local_stack, run, stop_process  # noqa: E402

SCENARIOS = ("login", "session", "list", "permission", "audit", "audit_burst", "export")


def validate_target(port):
    if type(port) is not int or port < 1 or port > 65535:
        raise ValueError("Expected local stack port")
    return f"http://127.0.0.1:{port}"


def command_counts(raw):
    return {name: int(count) for name, count in re.findall(r"cmdstat_(\w+):calls=(\d+)", raw)}


def point_stats(heap, threads):
    size = re.search(r"heap\s+total\s+\d+K,\s+used\s+(\d+)K", heap)
    count = len(re.findall(r'^".+?"\s+#\d+', threads, flags=re.M))
    if not size or not count:
        raise ValueError("JDK 21 G1 heap and thread diagnostics required")
    return {"heapMiB": round(int(size.group(1)) / 1024, 1), "threads": count}


def measurements(summary):
    def number(name, stat):
        try:
            value = summary["metrics"][name]["values"][stat]
        except (KeyError, TypeError) as error:
            raise ValueError(f"Missing required measurement {name}/{stat}") from error
        if type(value) not in (int, float) or not math.isfinite(value) or value < 0:
            raise ValueError(f"Invalid measurement {name}/{stat}")
        return value

    result = {
        "failureRate": number("business_failures", "rate"),
        "httpFailureRate": number("http_req_failed", "rate"),
        "scenarios": {},
    }
    if result["httpFailureRate"] > 1 or result["failureRate"] > 1:
        raise ValueError("Failure rates must be between zero and one")
    for name in SCENARIOS:
        values = {key: number("lx_" + name, key) for key in ("p(95)", "p(99)", "count")}
        if type(values["count"]) is not int or not values["count"]:
            raise ValueError(f"No requests for {name}")
        result["scenarios"][name] = values
    return result


def verify_rate(counts):
    outcomes = [counts.get(name) for name in ("rate_limited", "rate_accepted")]
    if any(type(count) is not int or count <= 0 for count in outcomes) or sum(outcomes) != 18:
        return ["Rate probe must account for all 18 requests, with both 200 and 429"]
    return []


def compare(baseline, current):
    failures = []
    for report in (baseline, current):
        rate = report.get("failureRate")
        if type(rate) not in (int, float) or not math.isfinite(rate) or not 0 <= rate <= 1:
            raise ValueError("Expected a valid failure rate")
    if baseline["failureRate"] >= 0.001:
        raise ValueError("Cannot use a failing benchmark as the baseline")
    if current["httpFailureRate"] >= 0.001:
        failures.append("HTTP failure rate is at least 0.1%")
    if current["failureRate"] >= 0.001:
        failures.append("Business failure rate is at least 0.1%")
    for name in SCENARIOS:
        for key in ("p(95)", "p(99)"):
            old = baseline["scenarios"][name][key]
            new = current["scenarios"][name][key]
            if any(type(n) not in (int, float) or not math.isfinite(n) or n <= 0 for n in (old, new)):
                raise ValueError(f"Invalid comparison for {name}/{key}")
            if new > old * 1.1:
                failures.append(f"{name} {key} {new:.2f}ms exceeds baseline {old:.2f}ms by >10%")
    return failures


def verify_soak(samples):
    if len(samples) < 50 or samples[-1]["elapsed"] - samples[0]["elapsed"] < 1800:
        return ["At least 30 minutes and 50 valid samples required"]
    failures = []
    if any(not 0 < right["elapsed"] - left["elapsed"] <= 75 for left, right in zip(samples, samples[1:])):
        failures.append("Missing continuous diagnostics")
    # Compare medians after warm-up. Exclude startup and the final drained sample.
    early, late = samples[len(samples) // 4 : len(samples) // 2], samples[-11:-1]
    for service in SERVICES:
        for label, tolerance in (("threads", 5), ("heapMiB", 128)):
            start = median(s["services"][service][label] for s in early)
            end = median(s["services"][service][label] for s in late)
            if end > start + tolerance:
                failures.append(f"{service} {label} grew from {start} to {end}")
    if median(s["connections"] for s in late) > median(s["connections"] for s in early) + 2:
        failures.append("Persistent growth in PostgreSQL connections")
    return failures


def scrape_values(service, raw):
    required = {"jvm_threads_live_threads", "directBytes"}
    if service == "system":
        required.update(
            {
                "hikaricp_connections",
                "hikaricp_connections_active",
                "hikaricp_connections_max",
                "hikaricp_connections_pending",
            }
        )
    if service in {"system", "bff", "auth"}:
        required.update(
            {"lucidx_audit_dead", "lucidx_audit_pending", "lucidx_audit_confirmed_total", "lucidx_audit_errors_total"}
        )

    values = {}
    for line in raw.splitlines():
        if not line or line.startswith("#"):
            continue
        metric, _, text = line.partition(" ")
        name = metric.partition("{")[0]
        if name == "jvm_buffer_memory_used_bytes" and 'id="direct"' in metric:
            name = "directBytes"
        if name not in required:
            continue
        if name in values or not re.fullmatch(r"(?:[0-9]+\.?[0-9]*)(?:[Ee][+-]?[0-9]+)?", text):
            raise ValueError(f"Invalid or duplicate metric {service}/{name}")
        value = float(text)
        if not math.isfinite(value):
            raise ValueError(f"Invalid metric {service}/{name}")
        values[name] = value

    missing = required - values.keys()
    if missing:
        raise ValueError(f"Missing {service} metrics: {sorted(missing)}")
    return values


def scrape(service, listener):
    port, token = listener
    validate_target(port)
    connection = HTTPConnection("127.0.0.1", port, timeout=5)
    limit = 1024 * 1024
    try:
        connection.request("GET", "/metrics", headers={"Authorization": "Bearer " + token})
        response = connection.getresponse()
        if response.status != 200:
            raise RuntimeError(f"{service} private metrics HTTP {response.status}")
        raw = response.read(limit + 1)
        if len(raw) > limit:
            raise ValueError("Oversized metrics response")
        return scrape_values(service, raw.decode("utf-8"))
    finally:
        connection.close()


def verify_resources(points):
    if len(points) < 50 or not all("metrics" in point and "redisClients" in point for point in points):
        return ["Continuous private metrics and Redis clients required"]
    early, late = points[len(points) // 4 : len(points) // 2], points[-11:-1]
    failures = []

    def growth(name, fn, tolerance):
        start = median(map(fn, early))
        end = median(map(fn, late))
        if end > start + tolerance:
            failures.append(f"{name} grew from {start} to {end}")

    growth("Redis clients", lambda point: point["redisClients"], 2)
    for service in SERVICES:
        for name, tolerance in (("jvm_threads_live_threads", 5), ("directBytes", 64 * 1024**2)):
            growth(f"{service} {name}", lambda p: p["metrics"][service][name], tolerance)
        if service != "gateway":
            if any(p["metrics"][service]["lucidx_audit_dead"] for p in points):
                failures.append(f"{service} has audit dead letters")
            growth(f"{service} audit backlog", lambda p: p["metrics"][service]["lucidx_audit_pending"], 50)

    hikari = [point["metrics"]["system"] for point in points]
    if any(p["hikaricp_connections"] > p["hikaricp_connections_max"] for p in hikari):
        failures.append("Hikari exceeded pool budget")
    if median(p["hikaricp_connections_pending"] for p in hikari[-11:-1]) > 0:
        failures.append("Persistent Hikari waiters")
    growth("Hikari connections", lambda p: p["metrics"]["system"]["hikaricp_connections"], 2)
    return failures


def verify_audit(scenarios, db, sources):
    """Check isolated delivery, accounting separately for the two export operations."""
    failures = []
    for name, scenario in (
        ("credentials", "login"),
        ("logins", "login"),
        ("bursts", "audit_burst"),
        ("exports", "export"),
    ):
        if db[name] != scenarios[scenario]["count"]:
            failures.append(f"Audit {name} did not match k6 {scenario}")
    for name in ("unmatched", "outbox", "duplicates"):
        if db[name]:
            failures.append(f"Audit {name}: {db[name]}")
    for service in ("system", "auth", "bff"):
        source = sources[service]
        if db[service] != source["confirmed"]:
            failures.append(f"{service} event and confirmation counts disagree")
        for key in ("pending", "dead", "errors"):
            if source[key]:
                failures.append(f"{service} audit {key}: {source[key]}")
    return failures


def drain_audit(pg, listeners, scenarios, *, read_metrics=scrape):
    # This is a separate window after k6 and the last resource sample. Do not sample away saturation.
    started = time.monotonic()
    while True:
        sources = {}
        for name in ("system", "auth", "bff"):
            values = read_metrics(name, listeners[name])
            sources[name] = {
                key.removesuffix("_total"): values["lucidx_audit_" + key]
                for key in ("confirmed_total", "pending", "dead", "errors_total")
            }
        db = json.loads(
            pg_sql(
                pg,
                """
            WITH observed AS (
              SELECT event_id, tenant_id, source, outcome, operation
              FROM lx_sys_audit_event WHERE operation NOT IN ('bench.history', 'bench.burst')
            )
            SELECT json_build_object(
              'credentials', count(*) FILTER (WHERE e.operation='auth:credential' AND e.outcome='SUCCESS'),
              'logins', count(*) FILTER (WHERE e.operation='bff:login' AND e.outcome='SUCCESS'),
              'bursts', count(*) FILTER (WHERE e.operation='system:audit:export' AND e.outcome='SUCCESS'),
              'exports', count(*) FILTER (WHERE e.operation='system:user:export' AND e.outcome='SUCCESS'),
              'system', count(*) FILTER (WHERE e.source='SYSTEM'),
              'auth', count(*) FILTER (WHERE e.source='AUTH'),
              'bff', count(*) FILTER (WHERE e.source='BFF'),
              'unmatched', count(*) FILTER (WHERE e.event_id IS NULL OR r.event_id IS NULL
                  OR e.source <> r.source OR e.tenant_id IS DISTINCT FROM r.tenant_id),
              'duplicates', count(e.event_id) - count(DISTINCT e.event_id),
              'outbox', (SELECT count(*) FROM lx_sys_audit_outbox)
            ) FROM observed e FULL JOIN lx_sys_audit_receipt r ON e.event_id=r.event_id;
        """,
            )
        )
        failures = verify_audit(scenarios, db, sources)
        elapsed = time.monotonic() - started
        if elapsed >= 30:
            failures.append("Audit did not reconcile within 30 seconds after load")
        if not failures or elapsed >= 30:
            return {"seconds": round(elapsed, 2), "db": db, "sources": sources}, failures
        time.sleep(min(1, 30 - elapsed))


def jvm_stats(process):
    if process.poll() is not None:
        raise RuntimeError("Service stopped under load")
    pid = str(process.pid)
    return point_stats(run("jcmd", pid, "GC.heap_info", timeout=15), run("jcmd", pid, "Thread.print", timeout=15))


def pg_sql(pg, statement):
    return run(
        "docker",
        "exec",
        "-i",
        pg,
        "psql",
        "-X",
        "-At",
        "-U",
        "postgres",
        "-d",
        "lucidx",
        "-v",
        "ON_ERROR_STOP=1",
        input=statement,
        timeout=90,
    )


def sample(processes, pg, redis, start, listeners, *, jvm=jvm_stats, read_metrics=scrape):
    elapsed = time.monotonic() - start
    with ThreadPoolExecutor(max_workers=4) as pool:
        services = dict(zip(SERVICES, pool.map(jvm, [processes[name] for name in SERVICES])))
        results = pool.map(read_metrics, SERVICES, [listeners[name] for name in SERVICES])
        metrics = dict(zip(SERVICES, results))
    connections = int(
        pg_sql(
            pg,
            "SELECT count(*) FROM pg_stat_activity WHERE datname='lucidx' "
            "AND backend_type='client backend' AND pid <> pg_backend_pid();",
        )
    )
    counts = command_counts(run("docker", "exec", redis, "redis-cli", "info", "commandstats"))
    clients = run("docker", "exec", redis, "redis-cli", "info", "clients")
    match = re.search(r"(?m)^connected_clients:(\d+)\s*$", clients)
    if not match:
        raise ValueError("Missing Redis client count")
    return {
        "elapsed": round(elapsed, 2),
        "services": services,
        "connections": connections,
        "metrics": metrics,
        "redisClients": int(match.group(1)),
        "redis": {key: counts.get(key, 0) for key in ("get", "set", "hget", "hset", "evalsha", "expire")},
    }


def rate_override():
    # Reduce only the disposable test route's bucket to exercise 429 at bounded concurrency.
    gateway = yaml.safe_load((CONFIG / "lucidx-gateway.yaml").read_text(encoding="utf-8"))
    key = "spring.cloud.gateway.server.webflux.routes"
    routes = gateway["spring"]["cloud"]["gateway"]["server"]["webflux"]["routes"]
    system = next(route for route in routes if route["id"] == "lucidx-system")
    system["metadata"].update({"lx-rate": 2, "lx-burst": 3})
    return {"gateway": {key: routes}}


def fingerprint(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def execute(args, executable):
    processes = {}
    options = rate_override() if args.mode == "rate" else None
    listeners = {}
    with local_stack(service_overrides=options, started=processes.update, metrics=listeners) as stack:
        ports, admin, pg, redis, logs = stack
        pg_sql(pg, (HERE / "fixtures.sql").read_text(encoding="utf-8"))
        print("Dataset committed. Starting isolated k6 run.", flush=True)
        env = {
            key: value
            for key, value in os.environ.items()
            if key.upper()
            in {"SYSTEMROOT", "PATH", "WINDIR", "HOME", "USERPROFILE", "TEMP", "TMP", "LOCALAPPDATA", "LANG"}
        }
        env.update(
            LX_BFF=validate_target(ports["bff"]),
            LX_EPHEMERAL_PASSWORD=admin,
            LX_MODE=args.mode,
            LX_SECONDS=str(args.seconds),
            LX_VUS=str(args.vus),
        )
        start = time.monotonic()
        points = [sample(processes, pg, redis, start, listeners)]
        process = subprocess.Popen(
            [executable, "run", "--quiet", "--no-usage-report", "--address", "", str(HERE / "platform.js")],
            env=env,
            cwd=logs,
        )
        try:
            while True:
                try:
                    code = process.wait(30)
                    break
                except subprocess.TimeoutExpired:
                    points.append(sample(processes, pg, redis, start, listeners))
                    system = points[-1]["metrics"]["system"]
                    print(
                        f"Sample {len(points)} after {points[-1]['elapsed']}s, "
                        f"System pending={system['lucidx_audit_pending']:g}, "
                        f"confirmed={system['lucidx_audit_confirmed_total']:g}, "
                        f"DB waiters={system['hikaricp_connections_pending']:g}",
                        flush=True,
                    )
                    if time.monotonic() - start > args.seconds + 120:
                        raise TimeoutError("k6 did not exit within its duration and grace period")
        finally:
            stop_process(process)
        points.append(sample(processes, pg, redis, start, listeners))
        summary = json.loads((logs / "metrics.json").read_text(encoding="utf-8"))
        report = {
            "commit": run("git", "rev-parse", "HEAD", cwd=ROOT),
            "dirty": bool(run("git", "status", "--porcelain", cwd=ROOT)),
            "jars": {name: fingerprint(logs / f"{name}.jar") for name in SERVICES},
            "inputs": {f: fingerprint(HERE / f) for f in ("platform.js", "fixtures.sql")},
            "utc": datetime.now(timezone.utc).isoformat(),
            "k6": run(executable, "version"),
            "mode": args.mode,
            "vus": args.vus if args.mode != "rate" else 1,
            "seconds": args.seconds,
            "exit": code,
            "samples": points,
            "failures": [],
        }
        if code:
            report["failures"].append(f"k6 exit {code}")
        if args.mode == "rate":
            report["counts"] = {
                key: summary["metrics"][key]["values"]["count"] for key in ("rate_limited", "rate_accepted")
            }
            report["failures"].extend(verify_rate(report["counts"]))
        else:
            report.update(measurements(summary))
            report["auditDrain"], failures = drain_audit(pg, listeners, report["scenarios"])
            report["failures"].extend(failures)
        if args.baseline:
            baseline = json.loads(args.baseline.read_text(encoding="utf-8"))
            if (
                baseline["vus"] != args.vus
                or baseline["failures"]
                or baseline["exit"] != 0
                or baseline["mode"] not in {"mixed", "soak"}
                or baseline["inputs"] != report["inputs"]
            ):
                raise ValueError("Baseline must be successful with identical scenarios, fixtures and VU count")
            report["failures"].extend(compare(baseline, report))
        if args.mode == "soak":
            report["failures"].extend(verify_soak(points))
            report["failures"].extend(verify_resources(points))
        for name in SERVICES:
            if "OutOfMemoryError" in (logs / f"{name}.log").read_text(encoding="utf-8", errors="replace"):
                report["failures"].append(f"{name} OOM")
        output = logs / "report.json"
        output.write_text(json.dumps(report, indent=2), encoding="utf-8")
        print(f"Evidence: {output}")
        print(json.dumps({key: value for key, value in report.items() if key != "samples"}))
        return int(bool(report["failures"]))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["mixed", "rate", "soak"])
    parser.add_argument("--k6", default="k6")
    parser.add_argument("--seconds", type=int)
    parser.add_argument("--vus", type=int, default=5)
    parser.add_argument("--baseline", type=Path)
    args = parser.parse_args()
    if args.seconds is None:
        args.seconds = 1800 if args.mode == "soak" else 60
    if not 5 <= args.vus <= 25 or not 10 <= args.seconds <= 7200:
        parser.error("Use 5..25 VUs and 10..7200 seconds")
    if args.mode == "soak" and args.seconds < 1800:
        parser.error("A soak must last at least 30 minutes")
    if args.mode == "rate" and args.baseline:
        parser.error("Rate probes require only explicit 429 and success")
    executable = shutil.which(args.k6)
    if not executable or not shutil.which("jcmd"):
        parser.error("Install the official k6 CLI and JDK 21 tools")
    return execute(args, str(Path(executable).resolve()))


if __name__ == "__main__":
    sys.exit(main())
