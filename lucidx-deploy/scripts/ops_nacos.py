"""Read, verify and restore only the LucidX Nacos Data IDs. No credential arguments."""

import argparse
import hashlib
import json
import os
import re
import subprocess
from http.client import HTTPSConnection
from pathlib import Path
from urllib.parse import urlencode, urlsplit

import local_engine
import yaml

ROOT = Path(__file__).resolve().parents[2]
CONFIG = ROOT / "lucidx-deploy/nacos/config"
IDS = (
    "application-common.yaml",
    "shared-db.yaml",
    "shared-redis.yaml",
    "lucidx-system.yaml",
    "lucidx-auth.yaml",
    "lucidx-gateway.yaml",
    "lucidx-bff.yaml",
)
ADMIN = "/nacos/v3/admin/cs/config"
MAX_BYTES = 1_048_576


def endpoint(url):
    parts = urlsplit(url)
    if (
        parts.scheme != "https"
        or not parts.hostname
        or parts.username
        or parts.password
        or parts.query
        or parts.fragment
        or parts.path
        or not re.fullmatch(r"[a-zA-Z0-9.-]+(?::[0-9]+)?", parts.netloc)
        or parts.port == 0
    ):
        raise ValueError("Expected an administrator-configured HTTPS origin")
    return url


def context(namespace, group):
    if not all(re.fullmatch(r"[A-Za-z0-9_-]{1,128}", value) for value in (namespace, group)):
        raise ValueError("Invalid namespace or group")
    return {"namespaceId": namespace, "groupName": group}


def result(document, *, write):
    if not isinstance(document, dict) or type(document.get("code")) is not int or document["code"] != 0:
        raise RuntimeError("Nacos did not confirm request")
    data = document.get("data")
    if write:
        if data is not True:
            raise RuntimeError("Nacos rejected the update")
        return True
    if not isinstance(data, dict) or not isinstance(data.get("content"), str):
        raise RuntimeError("Nacos response missing content")
    return data["content"]


def check_template(value, depth=0):
    if depth > 36:
        raise ValueError("Too many YAML levels")
    if isinstance(value, list):
        for child in value:
            check_template(child, depth + 1)
    if isinstance(value, dict):
        for key, child in value.items():
            if not isinstance(key, str):
                raise ValueError("Invalid configuration key")
            if re.search(r"(?:^|[_.-])(?:password|secret|token|master-key|private-key|admin-key)$", key, re.I):
                if not isinstance(child, str) or not re.fullmatch(r"\$\{[A-Z][A-Z0-9_]*:?\}", child):
                    raise ValueError("Keep secrets outside configuration snapshots")
            check_template(child, depth + 1)


def validate(items):
    if not isinstance(items, dict) or set(items) != set(IDS):
        raise ValueError("Unexpected or missing LucidX Data ID")
    for name, value in items.items():
        if not isinstance(value, str) or len(value.encode()) > MAX_BYTES or "\x00" in value:
            raise ValueError(f"Invalid configuration size or type: {name}")
        try:
            if any(isinstance(t, yaml.tokens.AliasToken) for t in yaml.scan(value)):
                raise ValueError("Do not store YAML aliases in runtime templates")
            data = yaml.safe_load(value)
        except (yaml.YAMLError, RecursionError):
            raise ValueError(f"Invalid YAML: {name}") from None
        if not isinstance(data, dict) or not data:
            raise ValueError(f"Invalid configuration: {name}")
        check_template(data)
    return items


def defaults(directory=CONFIG):
    paths = {name: directory / name for name in IDS}
    if any(p.is_symlink() or not p.is_file() or p.stat().st_size > MAX_BYTES for p in paths.values()):
        raise ValueError("Expected seven bounded configuration templates")
    return validate({name: p.read_text(encoding="utf-8") for name, p in paths.items()})


def hashes(items):
    return {name: hashlib.sha256(value.encode()).hexdigest() for name, value in items.items()}


def save(dest, items, namespace, group):
    validate(items)
    data = {"schema": 1, **context(namespace, group), "sha256": hashes(items), "items": items}
    with os.fdopen(
        os.open(dest, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), "w", encoding="utf-8", newline="\n"
    ) as handle:
        json.dump(data, handle, indent=2, ensure_ascii=False)
        handle.write("\n")


def restore(path, namespace, group):
    if path.is_symlink() or not path.is_file() or path.stat().st_size > 12 * MAX_BYTES:
        raise ValueError("Expected a bounded configuration archive")
    try:
        doc = json.loads(path.read_text(encoding="utf-8"))
    except (ValueError, UnicodeError):
        raise ValueError("Invalid configuration snapshot") from None
    if (
        not isinstance(doc, dict)
        or doc.get("schema") != 1
        or any(doc.get(k) != v for k, v in context(namespace, group).items())
    ):
        raise ValueError("Incompatible snapshot namespace, group or version")
    items = validate(doc.get("items"))
    if doc.get("sha256") != hashes(items):
        raise ValueError("Snapshot integrity check failed")
    return items


class Client:
    def __init__(self, username, password, namespace, group, *, origin=None, local=None, initialize=False):
        self.scope = context(namespace, group)
        self.token = ""
        self.local = local
        self.server = None
        if not username or not password or bool(origin) == bool(local):
            raise ValueError("Provide credentials and a single target")
        if local:
            local_engine.require()
            if not re.fullmatch(r"[0-9a-f]{64}", local):
                raise ValueError("Expected the disposable Nacos container ID")
        else:
            self.server = urlsplit(endpoint(origin))
        if initialize:
            if not local:
                raise ValueError("Only the isolated launcher can initialize Nacos")
            self.request("POST", "/nacos/v3/auth/user/admin", {"password": password})
        response = self.request("POST", "/nacos/v3/auth/user/login", {"username": username, "password": password})
        token = response.get("accessToken")
        if not isinstance(token, str) or not re.fullmatch(r"[a-zA-Z0-9_.=-]{8,8192}", token):
            raise RuntimeError("Nacos login failed")
        self.token = token

    def request(self, method, path, values):
        body = urlencode(values)
        if method == "GET":
            path += "?" + body
            body = None
        try:
            if self.local:
                # Curl config on stdin keeps credentials out of URLs and process arguments.
                flags = [f'url = "http://127.0.0.1:8848{path}"', f'request = "{method}"']
                if self.token:
                    flags.append(f'header = "accessToken: {self.token}"')
                if body is not None:
                    flags.append(f'data = "{body}"')
                raw = subprocess.run(
                    [
                        "docker",
                        "exec",
                        "-i",
                        self.local,
                        "curl",
                        "-q",
                        "--noproxy",
                        "*",
                        "-fsS",
                        "--max-time",
                        "12",
                        "--max-filesize",
                        str(2 * MAX_BYTES),
                        "--config",
                        "-",
                    ],
                    input=("\n".join(flags) + "\n").encode(),
                    check=True,
                    capture_output=True,
                    timeout=16,
                ).stdout
            else:
                conn = HTTPSConnection(self.server.hostname, self.server.port or 443, timeout=15)
                try:
                    headers = {"Content-Type": "application/x-www-form-urlencoded"}
                    if self.token:
                        headers["accessToken"] = self.token
                    conn.request(method, path, body=body, headers=headers)
                    resp = conn.getresponse()
                    if resp.status != 200:
                        raise RuntimeError(f"Nacos HTTP {resp.status}")
                    raw = resp.read(2 * MAX_BYTES + 1)
                finally:
                    conn.close()
            if len(raw) > 2 * MAX_BYTES:
                raise RuntimeError("Nacos response too large")
            return json.loads(raw)
        except (ValueError, OSError, subprocess.SubprocessError):
            raise RuntimeError("Nacos API call failed, verify credentials and reachability") from None

    def get(self, name):
        return result(self.request("GET", ADMIN, {**self.scope, "dataId": name}), write=False)

    def put(self, name, content):
        values = {**self.scope, "dataId": name, "content": content, "type": "yaml"}
        return result(self.request("POST", ADMIN, values), write=True)


def export(client):
    return validate({name: client.get(name) for name in IDS})


def publish(client, items):
    validate(items)
    for name in IDS:
        client.put(name, items[name])
        if client.get(name) != items[name]:
            raise RuntimeError(f"Readback mismatch for {name}, restore the previous snapshot")
    if export(client) != items:
        raise RuntimeError("Configuration changed concurrently, stop rollout")
    return hashes(items)


def bootstrap(client, items):
    """Require a new, exclusively reserved group. Never infer absence from a failed GET."""
    validate(items)
    reply = client.request("GET", ADMIN + "/list", {**client.scope, "search": "accurate", "pageNo": 1, "pageSize": 1})
    data = reply.get("data") if isinstance(reply, dict) else None
    if (
        not isinstance(data, dict)
        or type(reply.get("code")) is not int
        or reply["code"] != 0
        or type(data.get("totalCount")) is not int
        or data["totalCount"] != 0
        or data.get("pageItems") != []
    ):
        raise RuntimeError("Initialization requires a confirmed empty Nacos group")
    return publish(client, items)


def replace(client, before, wanted):
    """Best-effort compensation with readback. The operator must serialize changes to this group."""
    validate(before)
    validate(wanted)
    attempted = []
    try:
        for name in IDS:
            if client.get(name) != before[name]:
                raise RuntimeError("Concurrent Nacos change")
            if wanted[name] != before[name]:
                attempted.append(name)
                client.put(name, wanted[name])
                if client.get(name) != wanted[name]:
                    raise RuntimeError("Readback mismatch")
        if export(client) != wanted:
            raise RuntimeError("Nacos drift after publish")
    except Exception as error:
        unresolved = set()
        for name in reversed(attempted):
            try:
                if client.get(name) == wanted[name]:
                    client.put(name, before[name])
                if client.get(name) != before[name]:
                    unresolved.add(name)
            except Exception:
                unresolved.add(name)
        try:
            current = export(client)
            unresolved.update(name for name in IDS if current[name] != before[name])
        except Exception:
            unresolved.update(IDS)
        if unresolved:
            raise RuntimeError("Stop rollout and reconcile: " + ", ".join(sorted(unresolved))) from error
        raise RuntimeError("Rollout aborted, verified previous configuration") from error
    return hashes(wanted)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("export", "verify", "import", "publish", "bootstrap", "plan"))
    parser.add_argument("--origin")
    parser.add_argument("--config-dir", type=Path, default=CONFIG)
    parser.add_argument("--namespace")
    parser.add_argument("--group", default="LUCIDX")
    parser.add_argument("--snapshot", type=Path)
    parser.add_argument("--before", type=Path)
    args = parser.parse_args()
    if args.action == "plan":
        print(json.dumps(hashes(defaults(args.config_dir)), sort_keys=True))
        return
    if not args.origin or not args.namespace:
        parser.error("Provide an explicit HTTPS admin origin and namespace")
    if args.action in ("publish", "bootstrap") and args.snapshot:
        parser.error("Use --config-dir to publish templates")
    if args.action in ("import", "export") and not args.snapshot:
        parser.error("A snapshot file is required")
    if args.action in ("import", "publish") and not args.before:
        parser.error("Supply a new --before path for a backup")
    client = Client(
        os.getenv("NACOS_USERNAME"), os.getenv("NACOS_PASSWORD"), args.namespace, args.group, origin=args.origin
    )
    if args.action == "bootstrap":
        print(json.dumps(bootstrap(client, defaults(args.config_dir)), sort_keys=True))
        return
    existing = export(client)
    if args.action == "export":
        save(args.snapshot, existing, args.namespace, args.group)
    else:
        wanted = restore(args.snapshot, args.namespace, args.group) if args.snapshot else defaults(args.config_dir)
        if args.action == "verify":
            if existing != wanted:
                raise RuntimeError("Configuration drift detected")
        else:
            save(args.before, existing, args.namespace, args.group)
            replace(client, existing, wanted)
        existing = wanted
    print(json.dumps(hashes(existing), sort_keys=True))


if __name__ == "__main__":
    main()
