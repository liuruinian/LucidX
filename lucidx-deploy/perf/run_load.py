"""Collect reproducible local k6 evidence. The runner never accepts a remote endpoint."""

import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
import hashlib
import json
import math
import os
from pathlib import Path
import re
import shutil
from statistics import median
import subprocess
import sys
import time

import yaml

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "scripts"))
from run_local_stack import CONFIG, ROOT, SERVICES, local_stack, run, stop_process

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
        if not isinstance(value, (int, float)) or not math.isfinite(value) or value < 0:
            raise ValueError(f"Invalid measurement {name}/{stat}")
        return value
    result = {"failureRate": number("business_failures", "rate"), "scenarios": {}}
    for name in SCENARIOS:
        values = {key: number("lx_" + name, key) for key in ("p(95)", "p(99)", "count")}
        if not values["count"]:
            raise ValueError(f"No requests for {name}")
        result["scenarios"][name] = values
    return result


def compare(baseline, current):
    failures = []
    if current["failureRate"] >= 0.001:
        failures.append("Business failure rate is at least 0.1%")
    for name in SCENARIOS:
        for key in ("p(95)", "p(99)"):
            old = baseline["scenarios"][name][key]
            new = current["scenarios"][name][key]
            if new > old * 1.1:
                failures.append(f"{name} {key} {new:.2f}ms exceeds baseline {old:.2f}ms by >10%")
    return failures


def verify_soak(samples):
    if len(samples) < 50 or samples[-1]["elapsed"] - samples[0]["elapsed"] < 1800:
        return ["At least 30 minutes and 50 valid samples required"]
    failures = []
    if any(right["elapsed"] - left["elapsed"] > 75 for left, right in zip(samples, samples[1:])):
        failures.append("Missing continuous diagnostics")
    # Compare medians after warm-up. Exclude startup and the final drained sample.
    early, late = samples[len(samples)//4:len(samples)//2], samples[-11:-1]
    for service in SERVICES:
        for label, tolerance in (("threads", 5), ("heapMiB", 128)):
            start = median(s["services"][service][label] for s in early)
            end = median(s["services"][service][label] for s in late)
            if end > start + tolerance:
                failures.append(f"{service} {label} grew from {start} to {end}")
    if median(s["connections"] for s in late) > median(s["connections"] for s in early) + 2:
        failures.append("Persistent growth in PostgreSQL connections")
    return failures


def jvm_stats(process):
    if process.poll() is not None:
        raise RuntimeError("Service stopped under load")
    pid = str(process.pid)
    return point_stats(run("jcmd", pid, "GC.heap_info", timeout=15),
                       run("jcmd", pid, "Thread.print", timeout=15))


def pg_sql(pg, statement):
    return run("docker", "exec", "-i", pg, "psql", "-X", "-At", "-U", "postgres", "-d", "lucidx",
               "-v", "ON_ERROR_STOP=1", input=statement, timeout=90)


def sample(processes, pg, redis, start):
    elapsed = time.monotonic() - start
    with ThreadPoolExecutor(max_workers=4) as pool:
        services = dict(zip(SERVICES, pool.map(jvm_stats, [processes[name] for name in SERVICES])))
    connections = int(pg_sql(pg, "SELECT count(*) FROM pg_stat_activity WHERE datname='lucidx' "
                                 "AND backend_type='client backend' AND pid <> pg_backend_pid();"))
    counts = command_counts(run("docker", "exec", redis, "redis-cli", "info", "commandstats"))
    return {"elapsed": round(elapsed, 2), "services": services, "connections": connections,
            "redis": {key: counts.get(key, 0) for key in ("get", "set", "hget", "hset", "evalsha", "expire")}}


def rate_override():
    # Reduce only the disposable test route's bucket to exercise 429 at bounded concurrency.
    gateway = yaml.safe_load((CONFIG / "lucidx-gateway.yaml").read_text(encoding="utf-8"))
    key = "spring.cloud.gateway.server.webflux.routes"
    routes = gateway["spring"]["cloud"]["gateway"]["server"]["webflux"]["routes"]
    system = next(route for route in routes if route["id"] == "lucidx-system")
    args = next(item["args"] for item in system["filters"] if item["name"] == "RequestRateLimiter")
    args["redis-rate-limiter.replenishRate"] = 2
    args["redis-rate-limiter.burstCapacity"] = 3
    return {"gateway": {key: routes}}


def fingerprint(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def execute(args, executable):
    processes = {}
    options = rate_override() if args.mode == "rate" else None
    with local_stack(service_overrides=options, started=processes.update) as (ports, admin, pg, redis, logs):
        pg_sql(pg, (HERE / "fixtures.sql").read_text(encoding="utf-8"))
        print("Dataset committed. Starting isolated k6 run.", flush=True)
        env = {key: value for key, value in os.environ.items() if key.upper() in {
            "SYSTEMROOT", "PATH", "WINDIR", "HOME", "USERPROFILE", "TEMP", "TMP", "LOCALAPPDATA", "LANG"}}
        env.update(LX_BFF=validate_target(ports["bff"]), LX_EPHEMERAL_PASSWORD=admin, LX_MODE=args.mode,
                   LX_SECONDS=str(args.seconds), LX_VUS=str(args.vus))
        start = time.monotonic()
        points = [sample(processes, pg, redis, start)]
        process = subprocess.Popen([executable, "run", "--quiet", "--no-usage-report", "--address", "",
                                    str(HERE / "platform.js")], env=env, cwd=logs)
        try:
            while True:
                try:
                    code = process.wait(30)
                    break
                except subprocess.TimeoutExpired:
                    points.append(sample(processes, pg, redis, start))
                    print(f"Sample {len(points)} after {points[-1]['elapsed']}s", flush=True)
                    if time.monotonic() - start > args.seconds + 120:
                        raise TimeoutError("k6 did not exit within its duration and grace period")
        finally:
            stop_process(process)
        points.append(sample(processes, pg, redis, start))
        summary = json.loads((logs / "metrics.json").read_text(encoding="utf-8"))
        report = {"commit": run("git", "rev-parse", "HEAD", cwd=ROOT),
                  "dirty": bool(run("git", "status", "--porcelain", cwd=ROOT)),
                  "jars": {name: fingerprint(logs / f"{name}.jar") for name in SERVICES},
                  "inputs": {f: fingerprint(HERE / f) for f in ("platform.js", "fixtures.sql")},
                  "utc": datetime.now(timezone.utc).isoformat(), "k6": run(executable, "version"),
                  "mode": args.mode, "vus": args.vus if args.mode != "rate" else 1,
                  "seconds": args.seconds, "exit": code, "samples": points, "failures": []}
        if code:
            report["failures"].append(f"k6 exit {code}")
        if args.mode == "rate":
            report["counts"] = {key: summary["metrics"][key]["values"]["count"]
                                for key in ("rate_limited", "rate_accepted")}
        else:
            report.update(measurements(summary))
        if args.baseline:
            baseline = json.loads(args.baseline.read_text(encoding="utf-8"))
            if (baseline["vus"] != args.vus or baseline["failures"] or baseline["mode"] == "rate"
                    or baseline["inputs"] != report["inputs"]):
                raise ValueError("Baseline must be successful with identical scenarios, fixtures and VU count")
            report["failures"].extend(compare(baseline, report))
        if args.mode == "soak":
            report["failures"].extend(verify_soak(points))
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
