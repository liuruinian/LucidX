"""检查聚合模块的依赖边界，并可用独立临时工程验证 Maven Enforcer。"""

from __future__ import annotations

import argparse
from dataclasses import dataclass
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET

NS = {"m": "http://maven.apache.org/POM/4.0.0"}
ET.register_namespace("", NS["m"])
DEFAULT_ROOT = Path(__file__).resolve().parents[2]


@dataclass
class MavenModule:
    path: Path
    pom: ET.Element
    group: str
    artifact: str
    packaging: str
    kind: str


def text(element: ET.Element, path: str, default: str = "") -> str:
    node = element.find(path, NS)
    return node.text.strip() if node is not None and node.text else default


def read_modules(root: Path) -> list[MavenModule]:
    root = root.resolve()
    modules = []
    visited = set()

    def visit(directory: Path) -> None:
        directory = directory.resolve()
        if not directory.is_relative_to(root) or directory in visited:
            raise ValueError(f"模块越界或重复：{directory}")
        visited.add(directory)
        pom = ET.parse(directory / "pom.xml").getroot()
        relative = directory.relative_to(root)
        prefix = relative.parts[0] if relative.parts else ""
        kind = {
            "lucidx-common": "common",
            "lucidx-starters": "starter",
            "lucidx-services": "service",
            "lucidx-api": "api",
        }.get(prefix, "other")
        modules.append(MavenModule(
            relative, pom,
            text(pom, "m:groupId", text(pom, "m:parent/m:groupId")),
            text(pom, "m:artifactId"), text(pom, "m:packaging", "jar"), kind,
        ))
        for child in pom.findall("m:modules/m:module", NS):
            if not child.text or not child.text.strip():
                raise ValueError("聚合模块路径不能为空")
            visit(directory / child.text.strip())

    visit(root)
    return modules


def framework_dependency(group: str, artifact: str) -> bool:
    return (
        group.startswith(("org.springframework", "org.mybatis", "org.hibernate"))
        or group in {"com.baomidou", "org.redisson", "jakarta.servlet"}
    )


def check_policy(root: Path) -> list[str]:
    modules = read_modules(root)
    identities = {(module.group, module.artifact): module for module in modules}
    problems = []
    for module in modules:
        for dependency in module.pom.findall("m:dependencies/m:dependency", NS):
            group = text(dependency, "m:groupId").replace("${project.groupId}", module.group)
            artifact = text(dependency, "m:artifactId")
            target = identities.get((group, artifact))
            label = f"{module.path.as_posix()} -> {group}:{artifact}"
            if module.kind == "common" and target and target.kind in {"starter", "service"}:
                problems.append(f"R1：{label}")
            if module.kind == "starter" and target and target.kind == "starter":
                problems.append(f"R2：{label}")
            if target and target.kind == "service" and module.kind in {"starter", "service", "api"}:
                problems.append(f"R4：{label}")
            if module.kind == "api" and target and target.kind == "starter":
                problems.append(f"R4：契约不得依赖 Starter，{label}")
            if module.kind == "common" and framework_dependency(group, artifact):
                problems.append(f"R6：{label}")

        source = root / module.path / "src/main/java"
        if module.kind != "service" and source.exists():
            for file in source.rglob("*.java"):
                body = re.sub(
                    r'//[^\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'',
                    "", file.read_text(encoding="utf-8"), flags=re.DOTALL,
                )
                if re.search(r"@(?:org\.springframework\.boot\.autoconfigure\.)?SpringBootApplication\b", body):
                    problems.append(f"R5：启动类必须属于服务模块，{file.relative_to(root).as_posix()}")
    return problems


def exercise_enforcer(root: Path) -> None:
    executable = shutil.which("mvn")
    if executable is None:
        raise ValueError("找不到 Maven，不能验证 Enforcer")
    cases = [
        ("lucidx-common/lucidx-core", "org.springframework", "spring-web", "R6"),
        ("lucidx-starters/lucidx-web-spring-boot-starter", "com.lucidx", "lucidx-orm-spring-boot-starter", "R2"),
        ("lucidx-services/lucidx-system", "com.lucidx", "lucidx-bff", "R4"),
        ("lucidx-api/lucidx-api-system", "com.lucidx", "lucidx-bff", "R4"),
    ]
    scratch = root / "target/a0-enforcer"
    scratch.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=scratch) as temporary:
        for index, (module, group, artifact, rule) in enumerate(cases):
            pom = ET.parse(root / module / "pom.xml").getroot()
            parent = pom.find("m:parent", NS)
            relative = parent.find("m:relativePath", NS)
            relative.text = str(root / "lucidx-parent/pom.xml")
            dependencies = pom.find("m:dependencies", NS)
            dependency = ET.SubElement(dependencies, f"{{{NS['m']}}}dependency")
            ET.SubElement(dependency, f"{{{NS['m']}}}groupId").text = group
            ET.SubElement(dependency, f"{{{NS['m']}}}artifactId").text = artifact
            if group == "com.lucidx":
                ET.SubElement(dependency, f"{{{NS['m']}}}version").text = "${lucidx.version}"
            directory = Path(temporary) / str(index)
            directory.mkdir()
            target = directory / "pom.xml"
            ET.ElementTree(pom).write(target, encoding="utf-8", xml_declaration=True)
            command = [executable, "-B", "-ntp", "-f", str(target), "validate"]
            if Path(executable).suffix.lower() in {".cmd", ".bat"}:
                command = ["cmd", "/d", "/c", *command]
            result = subprocess.run(command, cwd=root, stdout=subprocess.PIPE,
                                    stderr=subprocess.STDOUT, text=True, encoding="utf-8",
                                    errors="replace", timeout=180, check=False)
            if not (result.returncode != 0 and rule in result.stdout
                    and "banned" in result.stdout.lower() and artifact in result.stdout):
                raise ValueError(f"Enforcer 负向场景未产生预期规则失败：{module} -> {artifact}，exit={result.returncode}")
            print(f"已验证 {rule} 负向场景：{module} -> {artifact}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=DEFAULT_ROOT)
    parser.add_argument("--exercise-enforcer", action="store_true")
    args = parser.parse_args()
    try:
        root = args.root.resolve()
        problems = check_policy(root)
        if problems:
            print("\n".join(problems))
            return 1
        print("模块依赖及启动类边界检查通过")
        if args.exercise_enforcer:
            exercise_enforcer(root)
        return 0
    except (OSError, ValueError, ET.ParseError, subprocess.TimeoutExpired) as error:
        print(f"构建策略检查失败：{error}")
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
