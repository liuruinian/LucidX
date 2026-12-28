"""Prepare a reproducible source snapshot. A local rehearsal cannot become a tagged release."""

import argparse
import hashlib
import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / ".github/scripts"))
from check_secrets import findings  # noqa: E402

CHECKSUMS = "SHA256SUMS"
NUMBER = r"(?:0|[1-9][0-9]*)"
DENIED = {
    ".git",
    ".tmp",
    ".superpowers",
    "target",
    "node_modules",
    "dist",
    "logs",
    "coverage",
    "__pycache__",
    ".idea",
    ".vscode",
    ".ssh",
    ".aws",
    "secrets",
    "playwright-report",
    "test-results",
}
EXTENSIONS = {
    ".java",
    ".ts",
    ".vue",
    ".py",
    ".txt",
    ".xml",
    ".sql",
    ".json",
    ".yaml",
    ".yml",
    ".md",
    ".imports",
    ".ps1",
    ".lua",
    ".scss",
    ".example",
    ".js",
    ".properties",
    ".html",
    ".mjs",
    ".service",
    ".tsv",
    ".conf",
    ".cmd",
    ".gitignore",
    ".dockerignore",
    ".sh",
}


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def write_json(path, data):
    with path.open("x", encoding="utf-8", newline="\n") as stream:
        json.dump(data, stream, sort_keys=True, ensure_ascii=False, indent=2)
        stream.write("\n")


def relative(name):
    path = PurePosixPath(name)
    if (
        not path.parts
        or path.is_absolute()
        or ".." in path.parts
        or path.as_posix() != name
        or re.search(r'[\x00-\x1f\\:"*?<>|]', name)
        or any(part[-1] in " ." or part[0] == " " for part in path.parts)
    ):
        raise ValueError("Unsafe relative path")
    return path


def safe_name(name):
    path = relative(name)
    if any(p.lower() in DENIED or p.lower().startswith(".env") and not p.endswith(".example") for p in path.parts):
        raise ValueError("Runtime paths are not distributable")
    if (
        path.suffix.lower() not in EXTENSIONS
        and name != "lucidx-deploy/docker/dev.env"
        and path.name
        not in {
            "LICENSE",
            "NOTICE",
            "Dockerfile",
            "mvnw",
            ".gitignore",
            ".editorconfig",
            ".gitattributes",
            ".dockerignore",
        }
    ):
        raise ValueError(f"Unreviewed source type: {name}")
    return path


def read_source(root, name):
    source = root / safe_name(name)
    if (
        not source.is_file()
        or source.resolve() != root.resolve() / name
        or source.stat().st_size > 16 * 1024**2
        or source.is_symlink()
    ):
        raise ValueError(f"Expected a regular source file: {name}")
    text = source.read_bytes().decode("utf-8")
    if (
        "\x00" in text
        or findings(Path(name), text)
        or name.endswith(".env")
        and any(line.strip() and not line.lstrip().startswith("#") for line in text.splitlines())
    ):
        raise ValueError(f"Content rejected: {name}")
    if name.endswith(".ps1"):
        text = text.replace("\r\n", "\n")
    return text.encode("utf-8")


def inventory(root):
    result = {}
    for path in sorted(root.rglob("*")):
        name = path.relative_to(root).as_posix()
        relative(name)
        if path.is_symlink() or path.resolve() != root.resolve() / name:
            raise ValueError("Linked release files are forbidden")
        if path.is_dir() or name == CHECKSUMS:
            continue
        if not path.is_file():
            raise ValueError("Only regular files can be delivered")
        result[name] = sha(path)
    if not result or len({x.casefold() for x in result}) != len(result):
        raise ValueError("Missing or ambiguous release files")
    return result


def write_sums(root):
    items = inventory(root)
    with (root / CHECKSUMS).open("x", encoding="utf-8", newline="\n") as stream:
        for name, digest in items.items():
            stream.write(f"{digest}  {name}\n")


def verify_sums(root):
    path = root / CHECKSUMS
    if not path.is_file() or path.is_symlink():
        raise ValueError("Missing independent checksum manifest")
    expected = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        digest, sep, name = line.partition("  ")
        if not sep or not re.fullmatch("[0-9a-f]{64}", digest) or name in expected or name == CHECKSUMS:
            raise ValueError("Invalid or duplicate checksum entry")
        relative(name)
        expected[name] = digest
    if expected != inventory(root):
        raise ValueError("Incomplete or modified package")


def verify_source(root, info):
    payload = root / "source.zip"
    index = root / "sources.json"
    if sha(payload) != info["sourceSha256"] or sha(index) != info["inventorySha256"]:
        raise ValueError("Source archive or inventory digest mismatch")
    sources = json.loads(index.read_text(encoding="utf-8"))
    with zipfile.ZipFile(payload) as archive:
        names = archive.namelist()
        if not sources or set(names) != set(sources) or len(set(n.casefold() for n in names)) != len(names):
            raise ValueError("Unexpected or duplicate source files")
        for entry in archive.infolist():
            name = entry.filename
            safe_name(name)
            if entry.file_size > 16 * 1024**2 or entry.external_attr >> 28 not in (0, 8):
                raise ValueError("Invalid source archive member")
            with archive.open(entry) as stream:
                if hashlib.file_digest(stream, "sha256").hexdigest() != sources[name]:
                    raise ValueError(f"Incorrect source payload: {name}")


def version(value, *, commercial):
    suffix = r"(?:-rc\.[1-9][0-9]*)?" if commercial else r"(?:-rc\.[1-9][0-9]*|-SNAPSHOT)?"
    if not re.fullmatch(rf"{NUMBER}\.{NUMBER}\.{NUMBER}" + suffix, value):
        raise ValueError("Use a reviewed release version, or --local for a rehearsal")
    return value


def git(*args):
    return (
        subprocess.run(["git", *args], cwd=ROOT, capture_output=True, check=True, timeout=90)
        .stdout.decode("utf-8")
        .rstrip("\n")
    )


def identity(commercial):
    commit = git("rev-parse", "HEAD")
    project = ET.parse(ROOT / "pom.xml").getroot()
    value = version(project.findtext("{*}parent/{*}version", ""), commercial=commercial)
    if value != json.loads((ROOT / "lucidx-fe/package.json").read_text(encoding="utf-8"))["version"]:
        raise ValueError("Frontend and backend versions disagree")
    dirty = bool(git("status", "--porcelain=v1", "--untracked-files=all"))
    if commercial and (dirty or git("rev-parse", "refs/tags/v" + value + "^{commit}") != commit):
        raise ValueError("Tagged clean checkout required")
    return {
        "version": value,
        "commit": commit,
        "dirty": dirty,
        "scope": "candidate" if commercial else "local",
        "database": "PostgreSQL 16",
        "isolation": "ROW",
    }


def snapshot(root, commercial=False):
    info = identity(commercial)
    names = sorted(
        name
        for name in git("ls-files", "-z", "--cached", "--others", "--exclude-standard").split("\0")
        if name and not name.startswith(".superpowers/")
    )
    if not names or len(set(name.casefold() for name in names)) != len(names):
        raise ValueError("Missing or ambiguous source names")
    root.mkdir(parents=True, exist_ok=False)
    sources = {}
    with zipfile.ZipFile(root / "source.zip", "x") as output:
        for name in names:
            payload = read_source(ROOT, name)
            sources[name] = hashlib.sha256(payload).hexdigest()
            member = zipfile.ZipInfo(name)
            member.create_system = 3
            member.external_attr = (0o100755 if name == "mvnw" else 0o100644) << 16
            output.writestr(member, payload, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
            if name in ("LICENSE", "NOTICE", "docs/RELEASE_NOTES.md"):
                (root / member.filename.split("/")[-1]).write_bytes(payload)
    write_json(root / "sources.json", sources)
    if commercial and info != identity(True):
        raise ValueError("Source checkout changed")
    info["sourceSha256"] = sha(root / "source.zip")
    info["inventorySha256"] = sha(root / "sources.json")
    info["migrations"] = {
        n: h
        for n, h in sources.items()
        if n.startswith("lucidx-deploy/sql/") and "/dev/" not in n and n.endswith(".sql")
    }
    info["configRevision"] = {
        n: h
        for n, h in sources.items()
        if n.startswith("lucidx-deploy/") and n.endswith((".yaml", ".example", ".lock.json"))
    }
    write_json(root / "source.json", info)
    verify_source(root, info)
    return info


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--verify", action="store_true")
    mode.add_argument("--local", action="store_true")
    mode.add_argument("--commercial", action="store_true")
    opts = parser.parse_args()
    if opts.verify:
        verify_sums(opts.output)
        verify_source(opts.output, json.loads((opts.output / "source.json").read_text(encoding="utf-8")))
        print("All checksums match. Verify the trusted SHA256SUMS digest independently.")
    else:
        info = snapshot(opts.output, opts.commercial)
        write_sums(opts.output)
        verify_sums(opts.output)
        print(info["scope"], info["version"], info["commit"], info["sourceSha256"])


if __name__ == "__main__":
    main()
