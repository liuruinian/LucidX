"""Exercise the packaged BFF in an isolated stack. No external target or credentials are accepted."""

import argparse
import json
import re
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing, contextmanager
from http.client import HTTPConnection
from http.cookies import SimpleCookie
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

import yaml
from run_load import command_counts, fingerprint, jvm_stats, scrape, validate_target
from run_local_stack import CONFIG, LOOPBACK, local_stack, run

MIB = 1024 * 1024
TRANSFER_BYTES = 112 * MIB
CHUNK = b"x" * 65536
CLIENTS = 6
ITERATIONS = 3000


def login(port, admin):
    cookies = SimpleCookie()
    with closing(HTTPConnection(LOOPBACK, port, timeout=15)) as conn:
        conn.request("GET", "/bff/auth/csrf")
        csrf = read_response(conn, cookies)
        headers = {
            "Content-Type": "application/json",
            "Cookie": cookie_header(cookies),
            "X-CSRF-Token": csrf["csrfToken"],
        }
        body = json.dumps({"tenantCode": "fixture", "username": "admin", "password": admin})

        conn.request("POST", "/bff/auth/login", body=body, headers=headers)
        profile = read_response(conn, cookies)["profile"]
        if profile["tenantCode"] != "fixture":
            raise ValueError("Unexpected login tenant")

    return cookie_header(cookies)


def read_response(conn, cookies=None):
    response = conn.getresponse()
    body = response.read()
    if response.status != 200:
        raise RuntimeError(f"BFF returned HTTP {response.status}")
    if cookies is not None:
        for name, value in response.getheaders():
            if name.lower() == "set-cookie":
                cookies.load(value)
    payload = json.loads(body)
    if payload.get("code") != 0:
        raise RuntimeError("BFF rejected the request")
    return payload["data"]


def cookie_header(jar):
    return "; ".join(item.OutputString(attrs=[]) for item in jar.values())


def command_totals(redis):
    counts = command_counts(run("docker", "exec", redis, "redis-cli", "info", "commandstats"))
    return {k: counts.get(k, 0) for k in ("set", "get", "hset", "hgetall", "hmget", "pexpireat", "evalsha")}


def summarize_profile(raw):
    stacks = re.findall(r"(?ms)^jdk\.ExecutionSample \{(.*?)^\}", raw)
    if not stacks:
        raise ValueError("JFR produced no execution samples")
    jackson = [stack for stack in stacks if "com.fasterxml.jackson." in stack or "tools.jackson." in stack]
    stores = ("com.lucidx.bff.auth.BffSessionService.", "com.lucidx.bff.auth.BffSessionHash.")
    sessions = [stack for stack in jackson if any(store in stack for store in stores)]
    return {"sampled": len(stacks), "jackson": len(jackson), "sessionJson": len(sessions)}


def profile_sessions(port, cookie, redis, process, logs):
    def reads(count):
        with closing(HTTPConnection(LOOPBACK, port, timeout=10)) as conn:
            for _ in range(count):
                conn.request("GET", "/bff/auth/session", headers={"Cookie": cookie})
                if read_response(conn)["profile"]["tenantCode"] != "fixture":
                    raise ValueError("Wrong session")

    with ThreadPoolExecutor(max_workers=CLIENTS) as workers:
        list(workers.map(reads, [150] * CLIENTS))
        before = command_totals(redis)
        pid = str(process.pid)

        # Request execution samples only. Never collect JVM environment, headers or command lines.
        with recorder(pid, logs):
            start = time.monotonic()
            list(workers.map(reads, [ITERATIONS] * CLIENTS))
            seconds = time.monotonic() - start

        after = command_totals(redis)
        recording = logs / "session.jfr"
        try:
            raw = run(
                "jfr", "print", "--events", "jdk.ExecutionSample", "--stack-depth", "96", str(recording), timeout=120
            )
            profile = summarize_profile(raw)
        finally:
            recording.unlink(missing_ok=True)
    return {
        "seconds": round(seconds, 3),
        "requests": CLIENTS * ITERATIONS,
        "profile": profile,
        "redis": {key: value - before[key] for key, value in after.items()},
    }


@contextmanager
def recorder(pid, logs):
    settings = logs / "samples.jfc"
    run(
        "jfr",
        "configure",
        "--input",
        "none",
        "+jdk.ExecutionSample#enabled=true",
        "+jdk.ExecutionSample#period=2ms",
        "--output",
        str(settings),
    )
    try:
        result = run("jcmd", pid, "JFR.start", "name=LxSession", "settings=samples.jfc", "maxsize=32m")
        if "Started recording" not in result:
            raise RuntimeError("Unable to start JDK execution sampling")
        try:
            yield
        finally:
            run("jcmd", pid, "JFR.stop", "name=LxSession", "filename=session.jfr")
    finally:
        settings.unlink(missing_ok=True)


class DownloadFixture(BaseHTTPRequestHandler):
    def log_message(self, format, *args):
        # Only aggregate results belong in this test. Never log request values.
        return

    def do_GET(self):
        if not self.headers.get("Authorization", "").startswith("Bearer "):
            self.send_error(401)
            return
        if self.path not in {"/system/stream", "/system/abort", "/system/oversize"}:
            self.send_error(404)
            return

        length = TRANSFER_BYTES if self.path != "/system/oversize" else 129 * MIB
        self.send_response(200)
        self.send_header("Content-Type", "application/octet-stream")
        self.send_header("Content-Disposition", "attachment; filename=fixture.bin")
        self.send_header("Content-Length", str(length))
        self.end_headers()
        try:
            for _ in range(length // len(CHUNK)):
                self.wfile.write(CHUNK)
                if self.path != "/system/stream":
                    time.sleep(0.002)
        except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
            if self.path == "/system/stream":
                raise
            self.server.cancelled[self.path].set()


@contextmanager
def download_fixture():
    with ThreadingHTTPServer((LOOPBACK, 0), DownloadFixture) as server:
        server.cancelled = {path: threading.Event() for path in ("/system/abort", "/system/oversize")}
        worker = threading.Thread(target=server.serve_forever, daemon=True)
        worker.start()
        try:
            yield server
        finally:
            server.shutdown()
            worker.join(5)
            if worker.is_alive():
                raise RuntimeError("Fixture server did not stop")


def stream_overrides(port):
    gateway = yaml.safe_load((CONFIG / "lucidx-gateway.yaml").read_text(encoding="utf-8"))
    routes = gateway["spring"]["cloud"]["gateway"]["server"]["webflux"]["routes"]
    for route in routes:
        if route["id"] == "lucidx-system":
            route["uri"] = validate_target(port)
            break
    else:
        raise ValueError("Missing System route")
    return {
        "gateway": {"spring.cloud.gateway.server.webflux.routes": routes},
        "bff": {"lucidx.bff.gateway.max-response-bytes": 128 * MIB},
    }


def check_transfer(stream, expected):
    total = 0
    while part := stream.read(len(CHUNK)):
        total += len(part)
        if total > expected or part != CHUNK[: len(part)]:
            raise ValueError("Invalid data in streaming response")
        if expected >= MIB:
            time.sleep(0.006)
    if total != expected:
        raise ValueError("Truncated streaming response")
    return total


def validate_memory(samples):
    if len(samples) < 3:
        raise ValueError("Too few memory samples during transfer")
    if max(point["heapMiB"] for point in samples) > 384:
        raise ValueError("Streaming used over 384 MiB of a 512 MiB heap")
    if max(point["directBytes"] for point in samples) > 128 * MIB:
        raise ValueError("JVM direct buffer usage exceeded 128 MiB")


def exercise_downloads(port, cookie, server, process, listener):
    def download(path):
        with closing(HTTPConnection(LOOPBACK, port, timeout=30)) as conn:
            conn.request("GET", "/bff/api/system/" + path, headers={"Cookie": cookie})
            response = conn.getresponse()
            if path == "oversize":
                if response.status != 502:
                    raise RuntimeError(f"Expected 502 for oversized stream, got {response.status}")
                return 0
            if response.status != 200 or response.getheader("Content-Length") != str(TRANSFER_BYTES):
                raise RuntimeError(f"Invalid file response, HTTP {response.status}")
            if "fixture.bin" not in response.getheader("Content-Disposition", ""):
                raise ValueError("Missing suggested filename")
            if path == "abort":
                return len(response.read(len(CHUNK)))
            return check_transfer(response, TRANSFER_BYTES)

    download("abort")
    if not server.cancelled["/system/abort"].wait(10):
        raise RuntimeError("Browser disconnect did not cancel the upstream download")
    download("oversize")
    if not server.cancelled["/system/oversize"].wait(10):
        raise RuntimeError("The proxy drained the entire oversized payload")

    samples = []
    with ThreadPoolExecutor(max_workers=CLIENTS) as workers:
        jobs = [workers.submit(download, "stream") for _ in range(CLIENTS)]
        while any(not job.done() for job in jobs):
            point = jvm_stats(process)
            point.update(scrape("bff", listener))
            samples.append(point)
            time.sleep(0.4)
        size = sum(job.result() for job in jobs)
    validate_memory(samples)
    return {"concurrent": CLIENTS, "receivedMiB": size / MIB, "samples": samples, "cancelled": True, "oversize": 502}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["session", "stream"])
    mode = parser.parse_args().mode
    processes = {}
    metrics = {}

    with download_fixture() as server:
        options = {"started": processes.update}
        if mode == "stream":
            options.update(service_overrides=stream_overrides(server.server_port), metrics=metrics)
        with local_stack(**options) as (ports, admin, _, redis, logs):
            port = ports["bff"]
            cookie = login(port, admin)
            if mode == "stream":
                report = exercise_downloads(port, cookie, server, processes["bff"], metrics["bff"])
            else:
                report = profile_sessions(port, cookie, redis, processes["bff"], logs)
            report.update(mode=mode, bff=fingerprint(logs / "bff.jar"), script=fingerprint(Path(__file__)))
            destination = logs / f"{mode}.json"
            destination.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
            print(f"Evidence: {destination}")
            print(json.dumps({k: v for k, v in report.items() if k != "samples"}))


if __name__ == "__main__":
    main()
