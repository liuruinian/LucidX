"""Validate the production Compose model and secret paths before any container operation."""

import argparse
import json
import os
import re
import subprocess
from pathlib import Path

import yaml

DEPLOY = Path(__file__).resolve().parents[1]
COMPOSE = DEPLOY / "docker-compose.saas.yaml"
TEMPLATE = yaml.safe_load(COMPOSE.read_text(encoding="utf-8"))
ROLES = tuple(TEMPLATE["services"])


def image(value):
    if not re.fullmatch(
        r"(?:[a-z0-9.-]+(?::[0-9]{1,5})?/)?(?:[a-z0-9][a-z0-9._-]*/)*"
        r"[a-z0-9][a-z0-9._-]*@sha256:[0-9a-f]{64}",
        value,
    ):
        raise ValueError("Each image must be an untagged repository and a SHA-256 manifest digest")


def secret(path, jwks=False):
    if not path.is_absolute() or path.is_symlink() or not path.is_file() or not 0 < path.stat().st_size <= 65536:
        raise ValueError("Provide regular, bounded, absolute secret files")
    data = path.read_bytes()
    if not data.strip() or b"\x00" in data or (not jwks and (b"\r" in data or b"\n" in data)):
        raise ValueError("Invalid secret file content")
    if os.name == "posix" and path.stat().st_mode & 0o007:
        raise ValueError("Secrets must not be accessible to other users")


def check_plaintext(text):
    for line in text.splitlines():
        name, _, value = line.strip().removeprefix("export ").partition("=")
        if name.strip() in TEMPLATE["secrets"] and value.strip():
            raise ValueError("Use file paths, not inline credentials, in the cloud env file")


def validate(document):
    services = document["services"]
    if set(services) != set(ROLES) or set(document.get("secrets", {})) != set(TEMPLATE["secrets"]):
        raise ValueError("Unexpected Compose roles or secrets")
    for role, service in services.items():
        image(service["image"])
        if service.get("ports") or service.get("privileged") or not service["read_only"]:
            raise ValueError("Unexpected public port or privileges")
        env = service.get("environment", {})
        if set(env) & set(TEMPLATE["secrets"]):
            raise ValueError("Credentials cannot be passed as environment values")
        expected = set(TEMPLATE["services"][role].get("secrets", []))
        if {entry["source"] for entry in service.get("secrets", [])} != expected:
            raise ValueError("Secret mounts do not match the role")
        if role in ("lucidx-auth", "lucidx-bff") and env["AUDIT_REDIS_DURABILITY_CONFIRMED"] != "true":
            raise ValueError("Confirm Redis durability and replay before deployment")
    auth = services["lucidx-auth"]
    path = next(x["source"] for x in auth["volumes"] if x["target"] == auth["environment"]["AUTH_JWK_FILE"])
    secret(Path(path), jwks=True)
    paths = [Path(s["file"]) for s in document["secrets"].values()] + [Path(path)]
    if len({p.resolve() for p in paths}) != len(paths):
        raise ValueError("Use a distinct secret file for each purpose")
    for p in paths[:-1]:
        secret(p)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--env-file", type=Path, required=True)
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    check_plaintext(args.env_file.read_text(encoding="utf-8-sig"))
    command = ["docker", "compose", "--env-file", str(args.env_file.resolve()), "-f", str(COMPOSE)]
    # No inherited overrides of the reviewed environment or Compose project.
    variables = set(re.findall(r"\$\{(\w+):", COMPOSE.read_text(encoding="utf-8")))
    env = {k: v for k, v in os.environ.items() if k not in variables and not k.startswith("COMPOSE_")}
    rendered = subprocess.run([*command, "config", "--format", "json"], env=env, capture_output=True, timeout=30)
    if rendered.returncode:
        raise SystemExit("Compose rejected the deployment input. Check required variables and image references.")
    validate(json.loads(rendered.stdout))
    print("Validated production Compose model and file mounts")
    if args.apply:
        subprocess.run([*command, "pull"], env=env, timeout=900, check=True)
        subprocess.run(
            [*command, "up", "-d", "--no-build", "--wait", "--wait-timeout", "300"], env=env, timeout=450, check=True
        )


if __name__ == "__main__":
    main()
