"""Cross-check an isolated release rehearsal. Success never approves a customer release."""

import argparse
import json
import re
import sys
from collections import Counter
from pathlib import Path

import bundle
import supply

sys.path.insert(0, str(bundle.ROOT / "lucidx-deploy/perf"))
import check_performance
from ops_nacos import IDS
from quickstart import APPLICATIONS

ROLES = frozenset(APPLICATIONS)
JOBS = frozenset(
    (
        "unit",
        "integration",
        "coverage",
        "runtime",
        "codegen",
        "standalone",
        "quality",
        "enforcer",
        "baseline",
        "scriptTests",
        "secretScan",
        "indexScan",
        "actionlint",
        "productionGuards",
        "type",
        "lint",
        "format",
        "frontendUnit",
        "frontendBuild",
        "fixtures",
        "stack",
        "single",
        "sentinel",
        "cluster",
        "extensions",
        "extensionE2e",
        "edge",
        "providers",
        "images",
        "compose",
        "kubernetes",
        "recovery",
        "mixed",
        "rate",
        "control",
        "session",
        "stream",
        "soak",
        "performanceGate",
        "packaging",
        "cleanBuild",
    )
)
SHA = re.compile(r"[a-f0-9]{64}")


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def read(folder, name):
    return json.loads((folder / (name + ".json")).read_text(encoding="utf-8"))


def key(role):
    return "LX_" + role.removeprefix("lucidx-").upper() + "_IMAGE"


def jobs(records):
    require(JOBS <= set(records), "Required job absent")
    for name, result in records.items():
        require(
            type(result["exit"]) is int
            and result["exit"] == 0
            and result["command"].strip()
            and SHA.fullmatch(result["logSha256"]),
            f"Missing or failed job: {name}",
        )


def cold_results(manifest, history, selected):
    """A successful run must not hide failures of the same command in the supplied history."""
    chosen = manifest["jobs"]["mixed"]
    require(chosen["runId"] == selected and chosen["exit"] == 0, "Mixed report does not match selected job")
    rows = [*manifest["jobs"].values(), *manifest.get("priorAttempts", [])]
    counted = {}
    for row in rows:
        if row["command"] != chosen["command"]:
            continue
        key = row["runId"]
        require(re.fullmatch("[a-f0-9]{10}", key) and key not in counted, "Missing or repeated mixed run ID")
        if key != selected:
            item = history.get(key)
            require(
                item
                and item["mode"] == "mixed"
                and item["runnerExit"] == row["exit"]
                and item["kind"] == ("repeat" if row["exit"] == 0 else "failed"),
                "Incorrect or omitted mixed test history",
            )
        counted[key] = row["exit"]
    require(
        set(counted)
        == {selected} | {k for k, v in history.items() if v["mode"] == "mixed" and v["kind"] != "diagnostic"},
        "Unaccounted mixed test",
    )
    return {
        "passed": sum(code == 0 for code in counted.values()),
        "failed": sum(code != 0 for code in counted.values()),
    }


def suites(summary, mode):
    totals = summary["totals"]
    require(
        summary.get("passed", True) is True and summary["mode"] == mode and summary["suites"] and totals["tests"] > 0,
        "Failed, empty or wrong test mode",
    )
    for row in [totals, *summary["suites"]]:
        require(
            type(row["tests"]) is int
            and row["tests"] >= 0
            and all(row[k] == 0 for k in ("failures", "skipped", "errors")),
            f"Failed or skipped {mode} tests",
        )
    require(
        totals["tests"] == sum(row["tests"] for row in summary["suites"])
        and all(SHA.fullmatch(row["sha256"]) for row in summary["suites"]),
        "Suite count or digest mismatch",
    )


def clean_build(info, build):
    require(
        build["passed"] is True
        and 0 < build["secondsThroughSmoke"] < 1800
        and [item["stage"] for item in build["steps"]] == ["clone", "prerequisites", "build-to-smoke", "check-runtime"]
        and all(type(item["code"]) is int and item["code"] == 0 for item in build["steps"])
        and all(
            info[k] == build[k] for k in ("commit", "dirty", "scope", "version", "sourceSha256", "inventorySha256")
        ),
        "Build incomplete, slow or from other sources",
    )


def payloads(info, jars):
    require(set(info["images"]) == ROLES, "Unexpected release roles")
    expected = {
        k.removeprefix("lucidx-"): v["payloadSha256"]["opt/lucidx/app.jar"]
        for k, v in info["images"].items()
        if k != "frontend"
    }
    require(jars == expected and all(SHA.fullmatch(d) for d in expected.values()), "Stale load-test artifacts")


def recovery(info, record):
    require(
        record["scope"] == "isolated-local-postgresql-row"
        and record["redisReplay"] is True
        and set(record["config"]) == set(IDS)
        and all(SHA.fullmatch(x) for x in record["config"].values()),
        "Incomplete configuration or AOF proof",
    )
    expected = {key(k): item["imageID"] for k, item in info["images"].items()}
    require(record["images"] == expected, "Recovery used another image set")
    for phase in ("upgrade", "rollback", "forward", "restore"):
        item = record[phase]
        same = item["systemImage"] == expected["LX_SYSTEM_IMAGE"]
        require(item["schema"] == 15 and same == (phase != "rollback"), f"Incorrect revision at {phase}")
    fingerprint = record["fingerprint"]
    require(
        fingerprint["rows"] > 0
        and fingerprint["tables"] > 0
        and SHA.fullmatch(fingerprint["sha256"])
        and record["restore"]["fingerprint"] == fingerprint,
        "Restored data differs",
    )


def kubernetes(info, report, sample):
    roles = {**info["images"], "lucidx-stock": sample}
    require(
        report["scope"] == "kind-local"
        and report["resources"] == 5 * len(roles)
        and set(report["images"]) == set(roles),
        "Incomplete local cluster",
    )
    for name, item in roles.items():
        require(report["images"][name].endswith("@" + item["ociDigest"]), f"Cluster used a different {name} image")
    require(
        report["network"] == {"frontendToBff": "allowed", "frontendToSystem": "denied"}, "Network policy not verified"
    )
    for step in ("rolling", "rollback", "eviction", "podLoss", "scale"):
        item = report[step]
        minimum = 1 if step in ("eviction", "podLoss") else 2
        require(
            item["minReady"] >= minimum
            and item["nodes"] >= 2
            and 2 <= item["peakDesired"] <= 3
            and 0 < item["peakConnections"] <= 80
            and 2 <= item["maxSystemPods"] <= 8
            and item["pdb"]["lucidx-system"] >= 1,
            f"Availability or database budget failed at {step}",
        )
    canary, scale = report["canary"], report["scale"]
    require(
        canary["probes"] == 2
        and canary["rejected"] == report["alternate"]
        and canary["recovered"] == report["images"]["lucidx-system"]
        and canary["rejected"] != canary["recovered"],
        "No verified recovery",
    )
    require(
        scale["peakDesired"] == scale["hpa"]["lucidx-system"] == 3 and scale["restoredCpuPercent"] == 70,
        "Scaling or configuration recovery incomplete",
    )
    for part, name in ((report["reads"], "count"), (canary, "reads"), (scale, "reads")):
        require(part[name] > 0 and part["errors"] == 0, "No successful continuous traffic proof")


def scan(report):
    levels = report["severity"]
    require(
        set(levels) == {"grype", "trivy"}
        and type(report["secrets"]) is int
        and report["secrets"] == 0
        and type(report["packages"]) is int
        and report["packages"] > 0
        and all(report.get(k) for k in ("syft", "grype", "grypeDb", "trivy"))
        and isinstance(report.get("findings"), list),
        "Supply-chain evidence incomplete or blocking",
    )
    # The inventory de-duplicates findings, while the scanners count every match.
    totals = {}
    for scanner, row in levels.items():
        for severity, count in row.items():
            require(
                type(count) is int
                and count >= 0
                and (not count or severity in {"MEDIUM", "LOW", "NEGLIGIBLE", "UNKNOWN", "INFO"}),
                "Blocked or invalid scanner count",
            )
            if count:
                totals[scanner, severity] = count
    details = Counter((scanner, level) for scanner, _, level, _, _ in report["findings"])
    require(
        set(details) == set(totals) and all(n <= totals[k] for k, n in details.items()),
        "Scanner findings contradict severity totals",
    )


def image_files(root, name, item, revision):
    archive = root / "oci" / (name + ".tar")
    require(
        item["archiveSha256"] == bundle.sha(archive)
        and item["scan"]["sbomSha256"] == bundle.sha(root / "sbom" / (name + ".cdx.json"))
        and item["ociDigest"] == supply.verify_oci(archive, item["imageID"], revision, item["payloadSha256"]),
        f"Image manifest or SBOM mismatch for {name}",
    )


def verify(package, evidence):
    for path in (package, evidence):
        bundle.verify_sums(path)
    info = read(package, "release")
    source = read(package, "source")
    bundle.verify_source(package, source)
    require(
        all(info[k] == value for k, value in source.items())
        and info["scope"] == "local"
        and info["database"] == "PostgreSQL 16"
        and info["isolation"] == "ROW",
        "Scope or metadata changed",
    )
    manifest = read(evidence, "commands")
    require(manifest["checksumsSha256"] == bundle.sha(package / bundle.CHECKSUMS), "Wrong evidence package")
    jobs(manifest["jobs"])
    for name in ("unit", "integration"):
        suites(read(evidence, name), name)
    clean_build(info, read(evidence, "clean-build"))
    recovery(info, read(evidence, "recovery"))
    stock = read(evidence, "stock")
    kubernetes(info, read(evidence, "kubernetes"), stock)
    scan(stock["scan"])
    image_files(evidence, "lucidx-stock", stock, info["revisionLabel"])
    scan(info["buildDependencies"])
    require(
        info["buildDependencies"]["sbomSha256"] == bundle.sha(package / "sbom/frontend-lock.cdx.json"),
        "Frontend lock inventory mismatch",
    )
    for name, item in info["images"].items():
        scan(item["scan"])
        image_files(package, name, item, info["revisionLabel"])
    folder = evidence / "performance"
    index = read(folder, "index")
    paths = {k: folder / (k + ".json") for k in ("reference", "mixed", "rate", "control", "session", "stream", "soak")}
    actual = check_performance.evaluate(paths)
    require(
        all(index[k] == v for k, v in actual.items()) and read(folder, "mixed")["commit"] == info["commit"],
        "Performance index or source mismatch",
    )
    payloads(info, actual["jars"])
    attempts = folder / "attempts"
    history = read(attempts, "index")["runs"] if attempts.exists() else {}
    results = cold_results(manifest, history, index["runs"]["mixed"]["id"])
    for key, item in history.items():
        require(re.fullmatch("[a-f0-9]{10}", key), "Invalid attempt ID")
        archive = attempts / (key + ".json")
        require(bundle.sha(archive) == item["sha256"], "Attempt digest changed")
        if item["kind"] == "repeat":
            check_performance.evaluate({**paths, "mixed": archive})
        elif item["kind"] == "failed":
            report = read(attempts, key)
            require(
                report["failures"] and report["failures"] == item["reasons"] and report["jars"] == actual["jars"],
                "Unverified failed run",
            )
        else:
            require(item["kind"] == "diagnostic", "Unrecognized attempt")
    return results


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--package", type=Path, required=True)
    parser.add_argument("--evidence", type=Path, required=True)
    options = parser.parse_args()
    repeated = verify(options.package, options.evidence)
    print("Local evidence cross-check passed. Standard cold mixed runs:", repeated)
    if repeated["failed"]:
        print("Cold latency varied across runs. Review the failed attempts before sign-off.")
    print("Commercial release remains NO-GO. Separate customer approval required.")
