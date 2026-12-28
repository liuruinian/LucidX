"""Negative boot probes against the packaged JARs and disposable loopback dependencies."""

import json
import secrets
import shutil
import tempfile
from contextlib import ExitStack
from pathlib import Path

from run_local_stack import (
    SERVICES,
    free_ports,
    jar_path,
    run,
    service_environment,
    start_infrastructure,
    start_service,
)


def key_contract(work):
    auth = shutil.copy2(jar_path("auth"), work / "offline-auth.jar")
    initial, rotation = work / "initial", work / "rotation"
    run("java", "-jar", auth, "prepare-keys", initial, cwd=work)
    current = initial / "active.jwks"
    before = current.read_bytes()
    run("java", "-jar", auth, "prepare-keys", rotation, current, cwd=work)
    if current.read_bytes() != before:
        raise RuntimeError("Original bundle changed")
    ids = {}
    for name, path in [
        ("old", current),
        *((key, rotation / (key + ".jwks")) for key in ("prepare", "active", "retired")),
    ]:
        keys = json.loads(path.read_text(encoding="utf-8"))["keys"]
        active = [item["kid"] for item in keys if "d" in item]
        if len(active) != 1:
            raise RuntimeError("Expected exactly one private key")
        ids[name] = active[0], {item["kid"] for item in keys}
    old, new = ids["old"][0], ids["active"][0]
    if (
        old == new
        or ids["prepare"] != (old, {old, new})
        or ids["active"][1] != {old, new}
        or ids["retired"] != (new, {new})
    ):
        raise RuntimeError("Unexpected key overlap")
    print("Offline key contract passed: init / prepare / active / retired.", flush=True)
    return current


def main():
    with tempfile.TemporaryDirectory(prefix="lucidx-boot-") as directory, ExitStack() as stack:
        work = Path(directory)
        key_path = key_contract(work)
        ports = free_ports((*SERVICES, "frontend"))
        pg_password = secrets.token_urlsafe(32)
        _, pg_port, _, redis_port = start_infrastructure(stack, pg_password)
        checks = []
        for name in SERVICES:
            # Omit a single critical value. All jobs must fail for this reason, not a connection error.
            env = service_environment(name, ports, pg_port, redis_port, pg_password, "", secrets.token_urlsafe(32))
            props = json.loads(env["SPRING_APPLICATION_JSON"])
            props["spring.profiles.active"] = "prod"
            env.update(
                SPRING_APPLICATION_JSON=json.dumps(props),
                AUTH_JWK_FILE=str(key_path),
                APISIX_ADMIN_URL="https://localhost:9180",
                APISIX_GATEWAY_URL="https://localhost:9443",
                APISIX_ADMIN_KEY=secrets.token_urlsafe(32),
                BFF_COOKIE_SECURE="true",
                BFF_SESSION_COOKIE_NAME="__Host-lx_session",
                BFF_ALLOWED_ORIGINS="https://localhost",
                AUTH_WEB_REDIRECT_URI="https://localhost/callback",
                AUTH_WEB_POST_LOGOUT_URI="https://localhost/",
                BFF_AUTH_REDIRECT_URI="https://localhost/bff/callback",
                AUTH_ISSUER="https://localhost",
                AUTH_JWKS_URI="https://localhost/oauth2/jwks",
                BFF_AUTH_JWKS_URI="https://localhost/oauth2/jwks",
                JWT_JWK_SET_URI="https://localhost/oauth2/jwks",
            )
            checks.append((name, start_service(stack, name, work, env)))
        for name, process in checks:
            status = process.wait(timeout=120)
            log = (work / (name + ".log")).read_text(encoding="utf-8", errors="replace")
            if status == 0 or "INTERNAL_API_TOKEN" not in log or "ProductionConfigurationValidator" not in log:
                raise RuntimeError(f"{name} did not reject missing internal token at startup as expected")
            print(f"{name} refused production startup as expected.", flush=True)


if __name__ == "__main__":
    main()
