"""Verify Docker exports and inventory runtime and build dependencies without exporting raw scanner output."""

import hashlib
import json
import os
import re
import subprocess
import tarfile
from collections import Counter
from contextlib import ExitStack
from pathlib import Path
from tempfile import TemporaryDirectory

from bundle import ROOT, relative, sha, write_json


def needs_review(expression):
    # This is triage only. Even familiar licenses need attribution and a distribution review.
    return expression not in {
        "Apache-2.0",
        "MIT",
        "BSD-2-Clause",
        "BSD-3-Clause",
        "ISC",
        "0BSD",
        "CC0-1.0",
        "Unlicense",
        "Zlib",
        "BlueOak-1.0.0",
    }


def validate_scans(grype, trivy):
    meta = grype.get("descriptor", {})
    database = meta.get("db", {})
    status = database.get("status", database)
    results = trivy.get("Results")
    if (
        meta.get("name") != "grype"
        or not meta.get("version")
        or not status.get("built")
        or status.get("valid", True) is not True
        or not isinstance(grype.get("matches"), list)
        or trivy.get("SchemaVersion") != 2
        or not isinstance(results, list)
        or not results
        or not all(r.get("Target") for r in results)
    ):
        raise ValueError("Missing scanner or database evidence")
    counts = {"grype": Counter(), "trivy": Counter()}
    findings = set()
    for match in grype["matches"]:
        item = match["vulnerability"]
        level = item["severity"].upper()
        counts["grype"][level] += 1
        artifact = match.get("artifact", {})
        findings.add(("grype", item["id"], level, artifact.get("name", ""), artifact.get("version", "")))
    for result in results:
        if result.get("Secrets"):
            raise ValueError("Sensitive material in input, see isolated scanner")
        for item in result.get("Vulnerabilities", []):
            level = item["Severity"].upper()
            counts["trivy"][level] += 1
            findings.add(("trivy", item["VulnerabilityID"], level, item["PkgName"], item["InstalledVersion"]))
    if any(c["HIGH"] or c["CRITICAL"] for c in counts.values()):
        raise ValueError("High or critical vulnerability detected")
    return {
        "severity": counts,
        "grype": meta["version"],
        "grypeDb": status["built"],
        "trivy": trivy.get("Trivy", {}).get("Version"),
        "findings": sorted(findings),
    }


def require_catalog(role, artifacts, results):
    types = {a["type"] for a in artifacts}
    scanned = {r.get("Type") for r in results}
    if role == "frontend-lock":
        lock = json.loads((ROOT / "lucidx-fe/package-lock.json").read_text(encoding="utf-8"))
        expected = {
            (v.get("name", k.split("node_modules/")[-1]), v["version"]) for k, v in lock["packages"].items() if k
        }
        packages = {(a["Name"], a["Version"]) for r in results if r.get("Type") == "npm" for a in r.get("Packages", [])}
        inventory = {(a.get("name"), a.get("version")) for a in artifacts if a["type"] == "npm"}
        if not expected or not expected <= packages or not expected <= inventory:
            raise ValueError("Incomplete npm inventory including development dependencies")
    elif (
        "apk" not in types
        or "alpine" not in scanned
        or role != "frontend"
        and ("java-archive" not in types or "jar" not in scanned)
    ):
        raise ValueError("Missing OS or application catalog")


def application(role):
    if role == "frontend":
        folder = ROOT / "lucidx-fe"
        result = {"etc/nginx/nginx.conf": sha(folder / "nginx.conf")}
        for item in (folder / "dist").rglob("*"):
            if item.is_symlink():
                raise ValueError("Linked frontend assets are not allowed")
            if item.is_file():
                result["srv/lucidx/" + item.relative_to(folder / "dist").as_posix()] = sha(item)
        if "srv/lucidx/index.html" not in result:
            raise ValueError("Build the frontend first")
        return result
    (jar,) = (ROOT / "lucidx-services" / role / "target").glob("*.jar")
    return {"opt/lucidx/app.jar": sha(jar)}


def verify_payload(streams, expected):
    actual = {}
    for stream in streams:
        with tarfile.open(fileobj=stream, mode="r|*") as layer:
            for item in layer:
                if item.isdir():
                    continue
                if not item.isfile() or item.name in actual or item.name not in expected:
                    raise ValueError("Unexpected application content or linked file")
                with layer.extractfile(item) as content:
                    actual[item.name] = hashlib.file_digest(content, "sha256").hexdigest()
    if not expected or actual != expected:
        raise ValueError("Exported application differs from the tested artifact")


def verify_oci(path, identifier, revision, payload=None):
    """Validate single-platform OCI metadata and stream each layer without extracting the archive."""
    with tarfile.open(path, "r:") as archive:
        entries = {}
        for entry in archive:
            relative(entry.name)
            if entry.name in entries or not (entry.isfile() or entry.isdir()):
                raise ValueError("Unexpected archive structure")
            entries[entry.name] = entry

        def descriptor(item, *, metadata=False):
            if not re.fullmatch("sha256:[a-f0-9]{64}", item["digest"]):
                raise ValueError("Invalid OCI digest")
            name = "blobs/" + item["digest"].replace(":", "/")
            entry = entries.get(name)
            if not entry or not entry.isfile() or entry.size != item["size"] or metadata and entry.size > 16 * 1024**2:
                raise ValueError("Missing or mis-sized blob")
            with archive.extractfile(entry) as stream:
                if metadata:
                    data = stream.read()
                    digest = hashlib.sha256(data)
                else:
                    digest = hashlib.file_digest(stream, "sha256")
            if "sha256:" + digest.hexdigest() != item["digest"]:
                raise ValueError("Corrupt image layer or metadata")
            if metadata:
                return json.loads(data)

        if "index.json" not in entries or entries["index.json"].size > 1024**2:
            raise ValueError("Require an OCI-compatible docker image save export")
        with archive.extractfile("index.json") as source:
            manifests = json.load(source)["manifests"]
        if len(manifests) != 1:
            raise ValueError("Expected one linux/amd64 manifest")
        manifest = descriptor(manifests[0], metadata=True)
        config = descriptor(manifest["config"], metadata=True)
        if (
            manifest["config"]["digest"] != identifier
            or config["architecture"] != "amd64"
            or config["os"] != "linux"
            or not manifest["layers"]
            or config["config"]["Labels"].get("org.opencontainers.image.revision") != revision
        ):
            raise ValueError("Image, platform or revision mismatch")
        for layer in manifest["layers"]:
            descriptor(layer)
        if payload is not None:
            # The two Dockerfiles end with one JAR copy, or the Nginx config and static assets.
            copies = 2 if "etc/nginx/nginx.conf" in payload else 1
            with ExitStack() as stack:
                streams = [
                    stack.enter_context(archive.extractfile("blobs/" + layer["digest"].replace(":", "/")))
                    for layer in manifest["layers"][-copies:]
                ]
                verify_payload(streams, payload)
        return manifests[0]["digest"]


def run(*cmd, cwd=None, timeout=600):
    env = dict(
        os.environ,
        SYFT_JAVASCRIPT_INCLUDE_DEV_DEPENDENCIES="true",
        GRYPE_DB_AUTO_UPDATE="false",
        SYFT_CHECK_FOR_APP_UPDATE="false",
        GRYPE_CHECK_FOR_APP_UPDATE="false",
        TRIVY_SKIP_VERSION_CHECK="true",
    )
    return (
        subprocess.run(cmd, cwd=cwd, env=env, check=True, timeout=timeout, stdout=subprocess.PIPE)
        .stdout.decode("utf-8")
        .strip()
    )


def databases():
    status = json.loads(run("trivy", "version", "--format", "json"))
    return {k: status[k]["UpdatedAt"] for k in ("VulnerabilityDB", "JavaDB")}


def catalog(role, root, reference=None, identifier=None):
    """Require all three tools and keep raw reports, machine paths and possible credential findings private."""
    cdx = root / "sbom" / (role + ".cdx.json")
    with TemporaryDirectory(prefix="lx-inventory-") as temp:
        work = Path(temp)
        if reference:
            source = ["docker:" + reference]
            scan = ["image", "--image-src", "docker", "--skip-java-db-update"]
            target = reference
        else:
            source = ["dir:lock", "--source-name", "lucidx-fe"]
            scan = ["fs", "--include-dev-deps", "--list-all-pkgs"]
            target = "lock"
            (work / target).mkdir()
            for name in ("package.json", "package-lock.json"):
                (work / target / name).write_bytes((ROOT / "lucidx-fe" / name).read_bytes())
        run("syft", "scan", *source, "-o", "syft-json=report.json", "-o", "cyclonedx-json=bom.json", cwd=temp)
        run("grype", "sbom:report.json", "-o", "json", "--file", "grype.json", "--fail-on", "high", cwd=temp)
        run(
            "trivy",
            *scan,
            "--skip-db-update",
            "--offline-scan",
            "--no-progress",
            "--format",
            "json",
            "--scanners",
            "vuln,secret",
            "--output",
            "trivy.json",
            target,
            cwd=temp,
        )

        def read(name):
            return json.loads((work / (name + ".json")).read_text(encoding="utf-8"))

        syft, grype, trivy, bom = (read(key) for key in ("report", "grype", "trivy", "bom"))
        report = validate_scans(grype, trivy)
        require_catalog(role, syft["artifacts"], trivy["Results"])
        if reference and (
            syft["source"]["metadata"]["imageID"] != identifier
            or grype["source"]["target"]["imageID"] != identifier
            or trivy["Metadata"]["ImageID"] != identifier
        ):
            raise ValueError("Scanner image differs from delivered image")
        if (
            bom["bomFormat"] != "CycloneDX"
            or not bom["components"]
            or not report["trivy"]
            or str(work).replace("\\", "/") in json.dumps(bom).replace("\\\\", "/")
        ):
            raise ValueError("Missing or nonportable CycloneDX bill of materials")
        write_json(cdx, bom)
        report.update(
            {
                "syft": syft["descriptor"]["version"],
                "packages": len(syft["artifacts"]),
                "sbomSha256": sha(cdx),
                "secrets": 0,
            }
        )
        licenses = []
        for item in syft["artifacts"]:
            entries = [x.get("spdxExpression") or x["value"] for x in item.get("licenses") or []]
            licenses.append(
                (
                    item["name"],
                    item["version"],
                    item["type"],
                    entries,
                    not entries or any(needs_review(x) for x in entries),
                )
            )
        return report, sorted(licenses)


def export(role, reference, revision, root, *, sample=None):
    archive = root / "oci" / (role + ".tar")
    identifier = run("docker", "image", "inspect", reference, "--format", "{{.Id}}")
    run("docker", "image", "save", "-o", str(archive), reference)
    if sample and role != "lucidx-stock":
        raise ValueError("Only the optional standalone example builds outside the reactor")
    payload = {"opt/lucidx/app.jar": sha(sample)} if sample else application(role)
    digest = verify_oci(archive, identifier, revision, payload)
    print(role, "verified OCI digest", digest, flush=True)
    summary, licenses = catalog(role, root, reference, identifier)
    return {
        "reference": reference,
        "ociDigest": digest,
        "imageID": identifier,
        "archiveSha256": sha(archive),
        "payloadSha256": payload,
        "scan": summary,
    }, licenses
