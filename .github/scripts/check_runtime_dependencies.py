"""Check the libraries that actually ship in Spring Boot archives, including shaded copies."""

import argparse
import re
from io import BytesIO
from pathlib import Path
from xml.etree import ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
SERVICES = ("auth", "system", "gateway", "bff")


def versions(root):
    props = ET.parse(root / "lucidx-dependencies/pom.xml").find("{*}properties")
    return {name: props.findtext("{*}" + name + ".version") for name in ("tomcat", "guava", "nacos-client")}


def inspect(path, expected, servlet):
    errors = []
    with ZipFile(path) as archive:
        libs = [key for key in archive.namelist() if key.startswith("BOOT-INF/lib/") and key.endswith(".jar")]
        names = [Path(key).name for key in libs]
        required = {
            "guava": expected["guava"],
            "nacos-client": str(expected["nacos-client"]) + "-pure",
            "nacos-common": expected["nacos-client"],
            "nacos-api": expected["nacos-client"],
        }
        if servlet:
            required.update({"tomcat-embed-" + k: expected["tomcat"] for k in ("core", "websocket", "el")})
        for package, version in required.items():
            hits = [key for key in names if re.match(re.escape(package) + r"-\d", key)]
            if hits != [f"{package}-{version}.jar"]:
                errors.append(f"{path.name} expected a single {package} {version}, got {hits}")
        for key in libs:
            name = Path(key).name
            if name == f"guava-{expected['guava']}.jar":
                continue
            with ZipFile(BytesIO(archive.read(key))) as nested:
                if any(
                    n.endswith(
                        ("com/google/common/collect/CompactHashMap.class", "com.google.guava/guava/pom.properties")
                    )
                    for n in nested.namelist()
                ):
                    errors.append(f"{path.name} includes a second copy of Guava in {name}")
    return errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--extra-servlet", type=Path, action="append", default=[])
    args = parser.parse_args()
    expected = versions(ROOT)
    errors = []
    for name in SERVICES:
        paths = list((ROOT / "lucidx-services" / ("lucidx-" + name) / "target").glob("*.jar"))
        if len(paths) != 1:
            errors.append(f"Expected one executable artifact for {name}, found {len(paths)}")
            continue
        errors.extend(inspect(paths[0], expected, name in ("auth", "system")))
    for path in args.extra_servlet:
        errors.extend(inspect(path, expected, True))
    if errors:
        raise SystemExit("\n".join(errors))
    print("Verified packaged dependencies in", len(SERVICES) + len(args.extra_servlet), "applications", expected)


if __name__ == "__main__":
    main()
