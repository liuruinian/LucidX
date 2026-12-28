"""Assemble trusted Maven builds for an empty PropertiesLauncher directory."""

import argparse
import re
import shutil
import tempfile
from pathlib import Path
from zipfile import is_zipfile

MODULES = Path(__file__).resolve().parents[2] / "lucidx-extensions"
LIBRARIES = {
    "rule": set(),
    "integration": set(),
    "report": {"pdfbox", "pdfbox-io", "fontbox"},
    "workflow": {"flowable-spring", "flowable-engine", "java-uuid-generator", "joda-time", "spring-orm"},
}
ARTIFACT = re.compile(r"([a-z][a-z0-9-]*)-(\d+\.\d+(?:\.\d+)*(?:-SNAPSHOT)?)\.jar")


def runtime_jars(module, target):
    required = LIBRARIES[module]
    if not required:
        return []

    libraries = {}
    for path in (target / "extension-lib").glob("*.jar"):
        match = ARTIFACT.fullmatch(path.name)
        if not match:
            raise ValueError(f"Unexpected runtime library {path.name}")
        name = match[1]
        engine = module == "workflow" and name.startswith("flowable-")
        if name in libraries or not (name in required or engine):
            raise ValueError(f"Unapproved or duplicate library {path.name}")
        libraries[name] = path

    missing = required - libraries.keys()
    if missing:
        raise ValueError(f"Rebuild {module} with clean package, missing {sorted(missing)}")
    return list(libraries.values())


def prepare(modules: Path, output: Path, features: list[str]) -> None:
    if not features or not set(features) <= LIBRARIES.keys() or len(set(features)) != len(features):
        raise ValueError("Select at least one distinct supported extension")
    if output.exists() or output.is_symlink():
        raise FileExistsError(output)

    files = []
    for feature in ["extension-support", *features]:
        name = f"lucidx-{feature}"
        target = modules / name / "target"
        builds = [path for path in target.glob(f"{name}-*.jar") if ARTIFACT.fullmatch(path.name)]
        if len(builds) != 1:
            raise ValueError(f"Expected one clean Maven build for {name}")
        files.extend(builds)
        if feature != "extension-support":
            files.extend(runtime_jars(feature, target))

    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        staging = Path(temp) / "extensions"
        staging.mkdir()
        for path in files:
            if path.is_symlink() or not path.resolve().is_relative_to(modules.resolve()) or not is_zipfile(path):
                raise ValueError(f"Invalid Maven artifact {path.name}")
            shutil.copyfile(path, staging / path.name)

        staging.rename(output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("features", nargs="+", choices=sorted(LIBRARIES))
    args = parser.parse_args()
    prepare(MODULES, args.output, args.features)
    print("Prepared " + ", ".join(args.features) + " in " + str(args.output))


if __name__ == "__main__":
    main()
