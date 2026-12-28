"""Verify optional add-ons with real, isolated PostgreSQL, Redis, System and browsers."""

import argparse
import json
import os
import secrets
import sys
import tempfile
from contextlib import ExitStack
from http.client import HTTPConnection
from pathlib import Path

import run_local_stack as local
from prepare_extensions import LIBRARIES, MODULES, prepare

FEATURES = sorted(LIBRARIES)
STATUS_PATH = "/open/lucidx/v1/status"


def sql(postgres, statement):
    return local.run(
        "docker",
        "exec",
        "-i",
        postgres,
        "psql",
        "-X",
        "-qAt",
        "-v",
        "ON_ERROR_STOP=1",
        "-U",
        "postgres",
        "-d",
        "lucidx",
        input=statement,
    )


def settings(features):
    props = {f"lucidx.extensions.{name}.enabled": True for name in features}
    if "integration" in features:
        props.update(
            {
                "lucidx.notify.enabled": True,
                "lucidx.storage.enabled": True,
                "lucidx.extensions.integration.archive": True,
                "lucidx.extensions.integration.open": True,
                "lucidx.extensions.integration.edge-token": secrets.token_urlsafe(40),
            }
        )
    font = os.environ.get("LUCIDX_TEST_FONT")
    if font and "report" in features:
        props["lucidx.extensions.report.font"] = str(Path(font).resolve(strict=True))
    return props


def verify_snapshot(port, internal, expected):
    connection = HTTPConnection(local.LOOPBACK, port, timeout=10)
    path = "/internal/system/permission/snapshot?tenantId=2&userId=10002"
    try:
        connection.request("GET", path, headers={"X-Lx-Internal-Token": internal})
        response = connection.getresponse()
        payload = json.load(response)
        if response.status != 200 or payload["code"] != 0:
            raise RuntimeError("System denied the authenticated internal snapshot")
        permissions = payload["data"]["permissions"]
    finally:
        connection.close()

    active = {name for name in FEATURES if f"system:{name}:list" in permissions}
    if active != set(expected) or "system:user:list" not in permissions:
        raise RuntimeError(f"Unexpected registered extensions {sorted(active)}")


def verify_history(pg, expected):
    names = sql(
        pg,
        """
        select tablename from pg_tables
        where schemaname = current_schema() and tablename like 'flyway_history_%'
        order by tablename;
    """,
    ).splitlines()
    if names != [f"flyway_history_{name}" for name in sorted(expected)]:
        raise RuntimeError(f"Unexpected Flyway histories {names}")
    if sql(pg, "select count(*) from flyway_schema_history where script like '%/extensions/%';") != "0":
        raise RuntimeError("Core history includes optional scripts")


def seed_extensions(pg):
    sql(pg, (local.DEPLOY / "sql/dev/seed-extension-e2e.sql").read_text(encoding="utf-8"))


def matrix():
    password, internal, client = (secrets.token_urlsafe(32) for _ in range(3))
    logs = local.ROOT / ".tmp/local-stack" / secrets.token_hex(5)
    logs.mkdir(parents=True)
    print(f"Matrix logs: {logs}", flush=True)
    with ExitStack() as infra:
        pg, pg_port, _, redis_port = local.start_infrastructure(infra, password)
        installed = set()
        checkpoints = [(FEATURES, [])] + [([name], [name]) for name in FEATURES]
        checkpoints.extend([(FEATURES, FEATURES), (FEATURES, []), ([], []), (["rule"], ["rule"])])
        for i, (loaded, enabled) in enumerate(checkpoints):
            ports = local.free_ports((*local.SERVICES, "frontend"))
            env = local.service_environment("system", ports, pg_port, redis_port, password, internal, client)
            props = json.loads(env["SPRING_APPLICATION_JSON"])
            props.update(settings(enabled))
            env["SPRING_APPLICATION_JSON"] = json.dumps(props)

            with ExitStack() as stack:
                folder = logs / str(i)
                folder.mkdir()
                extensions = None
                if loaded:
                    build = stack.enter_context(tempfile.TemporaryDirectory(dir=folder))
                    extensions = Path(build) / "lib"
                    prepare(MODULES, extensions, loaded)

                process = local.start_service(stack, "system", folder, env, extensions)
                local.wait_for(
                    "System", lambda: local.check_service(process, ports["system"], folder / "system.log"), 150
                )
                installed.update(enabled)
                verify_history(pg, installed)
                if enabled == FEATURES:
                    local.seed_admin(pg, secrets.token_urlsafe(20))
                    seed_extensions(pg)
                if i >= len(FEATURES) + 1:
                    verify_snapshot(ports["system"], internal, enabled)
                print(f"System UP, loaded={loaded}, enabled={enabled}, histories={sorted(installed)}", flush=True)
    return 0


def e2e():
    properties = settings(FEATURES)
    with tempfile.TemporaryDirectory() as work:
        plugins = Path(work) / "lib"
        prepare(MODULES, plugins, FEATURES)
        with local.local_stack(extensions=plugins, service_overrides={"system": properties}) as stack:
            ports, admin, pg, _, _ = stack
            verify_history(pg, FEATURES)
            seed_extensions(pg)
            extra = {"E2E_REPORT_CJK": "1" if os.environ.get("LUCIDX_TEST_FONT") else "0"}
            return local.browser_tests("extensions", ports, admin, extra)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["matrix", "e2e"])
    args = parser.parse_args()
    return matrix() if args.mode == "matrix" else e2e()


if __name__ == "__main__":
    sys.exit(main())
