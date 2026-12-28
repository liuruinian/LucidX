"""Build LucidX JARs, frontend assets and container images from Python."""

import argparse
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


SERVICES = ("lucidx-auth", "lucidx-system", "lucidx-bff", "lucidx-gateway")
NS = {"m": "http://maven.apache.org/POM/4.0.0"}


def project_version(root: Path = ROOT) -> str:
    document = ET.parse(root / "pom.xml").getroot()
    version = document.findtext("{*}version") or document.findtext("{*}parent/{*}version")
    if not version or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]*", version):
        raise ValueError("The root or parent POM must supply a literal project version")
    return version


def maven_executable(explicit: str | None) -> list[str]:
    if explicit:
        return [explicit]
    sys.path.insert(0, str(ROOT / ".github/scripts"))
    from project_maven import maven_command

    return maven_command()


def resolve_revision(root: Path, explicit: str | None) -> str:
    if explicit:
        if not re.fullmatch(r"[A-Za-z0-9._-]{1,120}", explicit):
            raise ValueError("Invalid image revision")
        return explicit
    revision = subprocess.run(
        ["git", "rev-parse", "HEAD"],
        cwd=root,
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
    ).stdout.strip()
    status = subprocess.run(
        ["git", "status", "--porcelain"],
        cwd=root,
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
    ).stdout
    return f"local-{revision}" if status else revision


def print_plan(version: str, tag: str, registry: str, root: Path = ROOT) -> None:
    for service in SERVICES:
        jar = root / "lucidx-services" / service / "target" / f"{service}-{version}.jar"
        print(f"{jar.relative_to(root).as_posix()} -> {registry}/{service}:{tag}")
    print(f"lucidx-fe/dist -> {registry}/frontend:{tag}")


def build(version: str, tag: str, registry: str, explicit_maven: str | None, explicit_revision: str | None) -> None:
    executable = maven_executable(explicit_maven)
    for metadata in ("lucidx-parent/pom.xml", "lucidx-dependencies/pom.xml"):
        subprocess.run([*executable, "-B", "-ntp", "-N", "install", "-f", metadata], cwd=ROOT, check=True)
    subprocess.run([*executable, "-B", "-ntp", "clean", "package"], cwd=ROOT, check=True)
    for service in SERVICES:
        jar = ROOT / "lucidx-services" / service / "target" / f"{service}-{version}.jar"
        if not jar.is_file():
            raise FileNotFoundError(f"Jar not found: {jar}")
    revision = resolve_revision(ROOT, explicit_revision)
    subprocess.run([sys.executable, str(ROOT / ".github/scripts/check_runtime_dependencies.py")], cwd=ROOT, check=True)
    npm = "npm.cmd" if os.name == "nt" else "npm"
    for command in (("ci", "--no-fund", "--no-audit"), ("run", "build")):
        subprocess.run([npm, *command], cwd=ROOT / "lucidx-fe", check=True)
    import quickstart

    quickstart.build(tag, revision, registry)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", help="Image tag override; JAR versions always come from the root POM")
    parser.add_argument("--registry", default="lucidx")
    parser.add_argument("--maven")
    parser.add_argument("--revision")
    parser.add_argument("--plan", action="store_true")
    arguments = parser.parse_args()
    version = project_version()
    tag = arguments.version or version
    if arguments.plan:
        print_plan(version, tag, arguments.registry)
        return
    build(version, tag, arguments.registry, arguments.maven, arguments.revision)


if __name__ == "__main__":
    main()
