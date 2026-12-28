"""Re-evaluate raw local performance reports. Keep failed diagnostics separate from release evidence."""

import argparse
import hashlib
import json
import math
from pathlib import Path

import run_colocated as lane
import run_load as load
import verify_bff


def require(ok, label):
    if not ok:
        raise ValueError(label)


def numeric(value):
    if isinstance(value, dict):
        for item in value.values():
            numeric(item)
    elif isinstance(value, list):
        for item in value:
            numeric(item)
    else:
        require(type(value) in (int, float) and math.isfinite(value) and value >= 0, "Invalid numeric observation")


def audit(observations, counts):
    numeric(observations)
    require(observations["seconds"] < 30, "Drain window exceeded")
    db = observations["db"]
    failures = load.verify_audit(counts, db, observations["sources"])
    require(not failures, ", ".join(failures))
    require(
        db["system"] >= db["bursts"] + db["exports"] and db["auth"] >= db["credentials"] and db["bff"] >= db["logins"],
        "Missing audit events by source",
    )


def resources(points):
    numeric(points)
    for point in points:
        for name in load.SERVICES:
            values = point["metrics"][name]
            required = {"jvm_threads_live_threads", "directBytes"}
            if name != "gateway":
                required.update(
                    {
                        "lucidx_audit_confirmed_total",
                        "lucidx_audit_dead",
                        "lucidx_audit_pending",
                        "lucidx_audit_errors_total",
                    }
                )
            if name == "system":
                required.update(
                    {
                        "hikaricp_connections",
                        "hikaricp_connections_active",
                        "hikaricp_connections_max",
                        "hikaricp_connections_pending",
                    }
                )
            require(required <= values.keys(), f"Missing private metrics for {name}")
            require(
                point["services"][name]["threads"] > 0 and values["jvm_threads_live_threads"] > 0,
                "Thread observations required",
            )
    errors = load.verify_soak(points) + load.verify_resources(points)
    require(not errors, ", ".join(errors))


def bff(control, current, stream, expected):
    require(
        control["mode"] == current["mode"] == "session" and stream["mode"] == "stream",
        "Incorrect BFF measurement modes",
    )
    require(control["bff"] != expected and current["bff"] == stream["bff"] == expected, "Mismatched BFF artifacts")
    require(control["script"] == current["script"] == stream["script"], "Different BFF verification scripts")

    def costs(result):
        profile, redis = result["profile"], result["redis"]
        numeric([profile, redis, result["seconds"]])
        require(result["requests"] == 18000 and result["seconds"] > 0, "Missing session workload")
        require(0 <= profile["sessionJson"] <= profile["sampled"] and profile["sampled"] > 0, "Invalid JFR sample")
        return ((redis["set"] + redis["hset"]) / result["seconds"], profile["sessionJson"] / profile["sampled"])

    old_writes, old_share = costs(control)
    writes, share = costs(current)
    require(
        old_writes > 0 and old_share > 0 and current["redis"]["evalsha"] >= current["requests"],
        "Missing Redis or JFR observations",
    )
    require(writes <= old_writes / 2 and share <= old_share / 2, "Session write or JSON sample reduction below 50%")
    require(
        stream["concurrent"] == verify_bff.CLIENTS
        and stream["cancelled"] is True
        and stream["oversize"] == 502
        and stream["receivedMiB"] == verify_bff.CLIENTS * verify_bff.TRANSFER_BYTES / verify_bff.MIB,
        "Transfer incomplete, not cancelled or unbounded",
    )
    numeric(stream["samples"])
    verify_bff.validate_memory(stream["samples"])
    return {"sessionSetAndHsetPerSecond": [old_writes, writes], "sessionJsonSampleShare": [old_share, share]}


def original_reference(path, expected):
    # Windows raw JSON has CRLF and no trailing newline. The Git archive has LF and a final newline.
    raw = path.read_bytes()
    variants = [raw]
    if b"\r" not in raw and raw.endswith(b"}\n"):
        variants.extend((raw[:-1], raw[:-1].replace(b"\n", b"\r\n")))
    if not any(hashlib.sha256(value).hexdigest() == expected for value in variants):
        raise ValueError("Unrecognized reference digest")
    return expected


def evaluate(paths):
    reports = {key: json.loads(path.read_text(encoding="utf-8")) for key, path in paths.items()}
    digests = {key: load.fingerprint(path) for key, path in paths.items()}
    original = json.loads(lane.ORIGINAL.read_text(encoding="utf-8"))
    matched, mixed, rate, soak = (reports[key] for key in ("reference", "mixed", "rate", "soak"))
    paired = original_reference(paths["reference"], mixed["baselineSha256"]["matched"])
    baseline = {"original": load.fingerprint(lane.ORIGINAL), "matched": paired}
    require(baseline["original"] == lane.ORIGINAL_SHA256, "Original baseline changed")
    for name, report in (("mixed", mixed), ("rate", rate), ("soak", soak)):
        require(
            report["mode"] == name
            and report["role"] == "candidate"
            and report["exit"] == 0
            and report["failures"] == [],
            "Unsuccessful " + name,
        )
        for key in ("jars", "commit", "runtime", "k6", "inputs", "config", "poolMax", "postgres", "driverSha256"):
            require(report[key] and report[key] == mixed[key], f"Mismatched {name}/{key}")
        require(not lane.verify_pool(report["samples"], report["poolMax"]), "Effective pool mismatch")
        if name == "rate":
            require(rate["vus"] == 1 and not load.verify_rate(rate["counts"]), "Rate probe failed")
            continue
        require(report["baselineSha256"] == baseline, "Wrong comparison reports")
        require(not lane.regressions(original, matched, report), f"Latency or error rate gate failed for {name}")
        audit(report["auditDrain"], report["scenarios"])
        require(report["samples"][-1]["elapsed"] >= report["seconds"], "Incomplete " + name)
    resources(soak["samples"])
    require(set(mixed["jars"]) == set(load.SERVICES), "All four service digests required")
    pre = json.loads(lane.ORIGINAL.with_name("pre-stage5.json").read_text(encoding="utf-8"))
    require(reports["control"]["bff"] == pre["jars"]["bff"], "Unknown pre-stage-5 BFF control")
    result = bff(reports["control"], reports["session"], reports["stream"], mixed["jars"]["bff"])
    return {"reports": digests, "baselineSha256": baseline, "jars": mixed["jars"], "comparison": result}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("reference", "mixed", "rate", "soak", "control", "session", "stream"):
        parser.add_argument("--" + key, type=Path, required=True)
    print(json.dumps(evaluate(vars(parser.parse_args())), indent=2))
