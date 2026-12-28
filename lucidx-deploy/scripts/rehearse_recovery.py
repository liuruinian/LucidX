"""Local V10 to V15, application rollback, Nacos readback, Redis AOF and fresh-cluster recovery drill."""

import argparse
import hashlib
import json
import re
import secrets
import time
from pathlib import Path
from tempfile import TemporaryDirectory

import ops_nacos as nacos
import pg_archive as pg
import quickstart as q


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def sql(cid, db, statement):
    return q.stack.run(
        "docker",
        "exec",
        "-i",
        cid,
        "psql",
        "-qXAt",
        "-v",
        "ON_ERROR_STOP=1",
        "-U",
        "postgres",
        "-d",
        pg.database(db),
        input=statement,
        timeout=40,
    )


def version(cid, db, expected):
    rows = sql(
        cid,
        db,
        """SELECT version FROM flyway_schema_history WHERE version IS NOT NULL
                           AND success ORDER BY installed_rank;""",
    ).splitlines()
    require(rows == list(map(str, range(1, expected + 1))), "Unexpected migration history")
    require(
        sql(cid, db, "SELECT count(*) FROM flyway_schema_history WHERE NOT success;") == "0",
        "A failed migration is present",
    )
    print("Flyway history checked through V" + str(expected), flush=True)


def fingerprint(cid, db):
    # Disposable fixtures only. SQL emits row counts and digests. No raw records leave PostgreSQL.
    tables = sql(
        cid,
        db,
        """SELECT tablename FROM pg_tables WHERE schemaname='public'
                            ORDER BY tablename;""",
    ).splitlines()
    require(
        {"lx_sys_tenant", "lx_sys_user", "lx_sys_audit_receipt", "flyway_schema_history"} <= set(tables),
        "Missing core tables",
    )
    statements = ["SET timezone TO 'UTC';"]
    for name in tables:
        require(bool(re.fullmatch(r"[a-z_][a-z0-9_]*", name)), "Unexpected relation")
        statements.append(f"""
            SELECT '{name}', count(*),
                   encode(sha256(convert_to(coalesce(string_agg(digest, '' ORDER BY digest), ''), 'UTF8')), 'hex')
            FROM (SELECT encode(sha256(convert_to(to_jsonb(t)::text, 'UTF8')), 'hex') AS digest
                  FROM public."{name}" AS t) AS rows;""")
    statements.append("""SELECT 'sequences', count(*),
                            encode(sha256(convert_to(coalesce(string_agg(to_jsonb(s)::text, '' ORDER BY sequencename),
                            ''), 'UTF8')), 'hex')
                         FROM (SELECT sequencename, last_value FROM pg_sequences WHERE schemaname='public') s;""")
    content = sql(cid, db, "\n".join(statements))
    require(len(content.splitlines()) == len(tables) + 1, "Incomplete table reconciliation")
    return {
        "tables": len(tables),
        "sha256": hashlib.sha256(content.encode()).hexdigest(),
        "rows": sum(int(row.split("|")[1]) for row in content.splitlines()[:-1]),
    }


def image_id(image):
    return q.stack.run("docker", "image", "inspect", "--format", "{{.Id}}", image)


def rollout(box, image, password, db, schema, phase):
    started = time.monotonic()
    box.env["LX_SYSTEM_IMAGE"] = image
    box.start()
    actual = q.stack.run("docker", "inspect", "--format", "{{.Image}}", box.cid("lucidx-system"))
    require(actual == image_id(image), "Unexpected System image")
    version(box.cid("postgres"), db, schema)
    q.smoke(box.port, password)
    print(phase, "image and browser flow verified", flush=True)
    return {"systemImage": actual, "schema": schema, "seconds": round(time.monotonic() - started, 3)}


def stop_apps(box):
    box.compose("stop", "--timeout", "45", *q.APPLICATIONS)


def check_cache(box):
    marker = secrets.token_hex(16)
    cmd = ["docker", "exec", box.cid("redis"), "redis-cli", "-e", "--raw"]
    require(q.stack.run(*cmd, "CONFIG", "GET", "appendonly").splitlines()[-1] == "yes", "AOF disabled")
    require(q.stack.run(*cmd, "SET", "lx:dr:fixture", marker, "EX", "900") == "OK", "Marker failed")
    require(q.stack.run(*cmd, "WAITAOF", "1", "0", "5000").splitlines()[0] == "1", "Redis fsync failed")
    box.compose("up", "-d", "--wait", "--force-recreate", "--no-deps", "redis")
    cmd[2] = box.cid("redis")
    require(q.stack.run(*cmd, "GET", "lx:dr:fixture") == marker, "Redis AOF replay failed")
    print("Redis fsync and AOF replay after replacement verified", flush=True)


def config_recovery(box, archive):
    before = nacos.export(box.config)
    nacos.save(archive, before, "public", "LUCIDX")
    require(before == q.local_config(), "Unexpected starting configuration")
    try:
        nacos.bootstrap(box.config, before)
    except RuntimeError as error:
        if "confirmed empty" not in str(error):
            raise
    else:
        raise RuntimeError("Nacos bootstrap overwrote a non-empty group")
    candidate = dict(before)
    key = "application-common.yaml"
    candidate[key] += "\nrecovery-drill:\n  revision: candidate\n"
    nacos.replace(box.config, before, candidate)
    previous = nacos.restore(archive, "public", "LUCIDX")
    result = nacos.replace(box.config, candidate, previous)
    require(nacos.export(box.config) == before, "Incomplete configuration rollback")
    print("Rolled forward and restored seven Nacos Data IDs", flush=True)
    return result


def drill(tag, legacy, directory):
    active = q.images(tag)["LX_SYSTEM_IMAGE"]
    require(legacy != tag, "Two distinct revisions are required")
    old = q.images(legacy)["LX_SYSTEM_IMAGE"]
    require(image_id(active) != image_id(old), "Distinct System images required")
    password = secrets.token_urlsafe(22)
    config, dump = directory / "nacos.json", directory / "lucidx.dump"
    report = {
        "schema": 1,
        "scope": "isolated-local-postgresql-row",
        "images": {key: image_id(value) for key, value in q.images(tag).items()},
    }
    with q.isolated(tag) as source:
        source.infrastructure()
        source.configure()
        report["config"] = config_recovery(source, config)
        source.env["LX_SYSTEM_IMAGE"] = old
        source.compose("up", "-d", "--no-deps", "--wait", "--wait-timeout", "180", "lucidx-system")
        cid = source.cid("postgres")
        version(cid, "lucidx", 10)
        q.stack.seed_admin(cid, password)
        source.compose("stop", "--timeout", "40", "lucidx-system")
        report["upgrade"] = rollout(source, active, password, "lucidx", 15, "Upgrade")
        stop_apps(source)
        # Never run down migrations or alter Flyway history to accommodate an old application.
        report["rollback"] = rollout(source, old, password, "lucidx", 15, "Rollback")
        stop_apps(source)
        report["forward"] = rollout(source, active, password, "lucidx", 15, "Re-upgrade")
        stop_apps(source)
        check_cache(source)
        report["redisReplay"] = True
        report["fingerprint"] = fingerprint(cid, "lucidx")
        started = time.monotonic()
        checksum = pg.backup(pg.Postgres(local=cid), "lucidx", dump)
        report["dump"] = {
            "sha256": checksum,
            "bytes": dump.stat().st_size,
            "seconds": round(time.monotonic() - started, 3),
        }
        print("Snapshot complete", report["fingerprint"], flush=True)
    # The first project's volumes have been removed. A separate empty instance has no shared state.
    started = time.monotonic()
    with q.isolated(tag) as target:
        target.env["LX_LOCAL_DATABASE"] = db = "lucidx_restored"
        target.infrastructure()
        target.config = target.nacos(initialize=True)
        imported = nacos.bootstrap(target.config, nacos.restore(config, "public", "LUCIDX"))
        require(imported == report["config"], "Fresh configuration differs")
        fresh = target.cid("postgres")
        require(fresh != cid, "Target server must be fresh")
        server = pg.Postgres(local=fresh)
        pg.restore(server, db, dump, checksum)
        try:
            pg.restore(server, db, dump, checksum)
        except RuntimeError as error:
            if "createdb failed" not in str(error):
                raise
        else:
            raise RuntimeError("An existing database was reused")
        compare = fingerprint(fresh, db)
        require(compare == report["fingerprint"], "Content or sequence mismatch")
        print("Verified fresh database, all table digests, sequences and overwrite refusal", flush=True)
        report["restore"] = rollout(target, active, password, db, 15, "Restore")
        report["restore"]["totalSeconds"] = round(time.monotonic() - started, 3)
        report["restore"]["fingerprint"] = compare
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--legacy-system-tag", required=True)
    parser.add_argument("--report", required=True, type=Path)
    args = parser.parse_args()
    q.local_engine.require()
    if args.report.exists():
        parser.error("Specify a new report path")
    with TemporaryDirectory(prefix="lx-isolated-restore-") as root:
        result = drill(args.tag, args.legacy_system_tag, Path(root))
    with args.report.open("x", encoding="utf-8", newline="\n") as handle:
        json.dump(result, handle, indent=2, sort_keys=True)
        handle.write("\n")
    print("Recovery drill complete", result["restore"]["totalSeconds"], "seconds to fresh login")


if __name__ == "__main__":
    main()
