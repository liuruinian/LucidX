"""检查聚合模块的依赖边界，并可用独立临时工程验证 Maven Enforcer。"""

from __future__ import annotations

import argparse
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

from project_maven import maven_command

NS = {"m": "http://maven.apache.org/POM/4.0.0"}
ET.register_namespace("", NS["m"])
DEFAULT_ROOT = Path(__file__).resolve().parents[2]

# 仅记录现存兼容读写器，非公司豁免。下线一个兼容格式时同步删除对应路径。
JACKSON2_READERS = frozenset(
    {
        "lucidx-services/lucidx-auth/src/main/java/com/lucidx/auth/redis/AuthorizationCodec.java",
        "lucidx-starters/lucidx-audit-spring-boot-starter/src/main/java/com/lucidx/common/audit/AuditJson.java",
        "lucidx-starters/lucidx-redis-spring-boot-starter/src/main/java/com/lucidx/common/redis/"
        "autoconfigure/LxRedisAutoConfiguration.java",
        "lucidx-tooling/lucidx-codegen/src/main/java/com/lucidx/codegen/Manifest.java",
    }
)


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
            "lucidx-extensions": "extension",
        }.get(prefix, "other")
        modules.append(
            MavenModule(
                relative,
                pom,
                text(pom, "m:groupId", text(pom, "m:parent/m:groupId")),
                text(pom, "m:artifactId"),
                text(pom, "m:packaging", "jar"),
                kind,
            )
        )
        for child in pom.findall("m:modules/m:module", NS):
            if not child.text or not child.text.strip():
                raise ValueError("聚合模块路径不能为空")
            visit(directory / child.text.strip())

    visit(root)
    return modules


def framework_dependency(group: str, artifact: str) -> bool:
    return group.startswith(("org.springframework", "org.mybatis", "org.hibernate")) or group in {
        "com.baomidou",
        "org.redisson",
        "jakarta.servlet",
    }


# Starter 自身对外承诺的能力。其他第三方运行时依赖需 optional，由服务显式选择。
# 使用完整坐标，避免同名第三方包、未知能力或新 profile 静默穿透。
STARTER_BASE = {
    "org.springframework.boot:spring-boot-autoconfigure",
    "org.springframework.boot:spring-boot-starter",
}
OWN_CAPABILITIES = {
    "web": {
        "org.springframework.boot:spring-boot-starter-webmvc",
        "org.springframework.boot:spring-boot-starter-validation",
        "org.springframework.security:spring-security-core",
    },
    "audit": {
        "com.fasterxml.jackson.core:jackson-databind",
        "com.fasterxml.jackson.datatype:jackson-datatype-jsr310",
        "org.springframework:spring-aop",
        "org.springframework:spring-tx",
        "org.aspectj:aspectjweaver",
    },
    "gateway": {"org.springframework.cloud:spring-cloud-starter-gateway-server-webflux"},
    "logging": {
        "tools.jackson.core:jackson-databind",
        "org.zalando:logbook-core",
        "org.zalando:logbook-servlet",
        "net.logstash.logback:logstash-logback-encoder",
    },
    "orm": {"com.baomidou:mybatis-plus-spring-boot4-starter", "com.baomidou:mybatis-plus-jsqlparser"},
    "redis": {
        "com.fasterxml.jackson.core:jackson-databind",
        "com.fasterxml.jackson.datatype:jackson-datatype-jsr310",
        "org.springframework.boot:spring-boot-starter-data-redis",
        "org.redisson:redisson",
    },
    "resource-server": {
        "org.springframework.boot:spring-boot-starter-oauth2-resource-server",
        "org.springframework.boot:spring-boot-starter-webmvc",
    },
}


def exports_external_capability(module: MavenModule, dependency: ET.Element, group: str, artifact: str) -> bool:
    if text(dependency, "m:scope", "compile") in {"test", "provided"}:
        return False
    if text(dependency, "m:optional").lower() == "true":
        return False
    domain = module.artifact.removeprefix("lucidx-").removesuffix("-spring-boot-starter")
    coordinate = f"{group}:{artifact}"
    return coordinate not in STARTER_BASE and coordinate not in OWN_CAPABILITIES.get(domain, set())


def check_policy(root: Path) -> list[str]:
    modules = read_modules(root)
    identities = {(module.group, module.artifact): module for module in modules}
    problems = []
    for module in modules:
        dependencies = module.pom.findall("m:dependencies/m:dependency", NS)
        dependencies += module.pom.findall("m:profiles/m:profile/m:dependencies/m:dependency", NS)
        for dependency in dependencies:
            group = text(dependency, "m:groupId").replace("${project.groupId}", module.group)
            artifact = text(dependency, "m:artifactId")
            target = identities.get((group, artifact))
            label = f"{module.path.as_posix()} -> {group}:{artifact}"
            if module.kind == "common" and target and target.kind in {"starter", "service"}:
                problems.append(f"R1：{label}")
            if module.kind == "starter" and target and target.kind == "starter":
                problems.append(f"R2：{label}")
            if (
                module.kind == "starter"
                and target is None
                and exports_external_capability(module, dependency, group, artifact)
            ):
                problems.append(f"R3：外部能力依赖必须声明 optional=true，{label}")
            if target and target.kind == "service" and module.kind in {"starter", "service", "api"}:
                problems.append(f"R4：{label}")
            if module.kind == "api" and target and target.kind == "starter":
                problems.append(f"R4：契约不得依赖 Starter，{label}")
            if target and target.kind == "extension":
                if module.kind != "extension" or artifact != "lucidx-extension-support":
                    problems.append(f"R7：可选扩展须独立加载，{label}")
            if module.kind == "extension" and target and target.kind == "service":
                problems.append(f"R7：扩展不得依赖服务实现，{label}")
            if module.kind == "common" and framework_dependency(group, artifact):
                problems.append(f"R6：{label}")

        source = root / module.path / "src/main/java"
        if source.exists():
            for file in source.rglob("*.java"):
                body = re.sub(
                    r'//[^\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'',
                    "",
                    file.read_text(encoding="utf-8"),
                    flags=re.DOTALL,
                )
                relative = file.relative_to(root).as_posix()
                if module.kind != "service" and re.search(
                    r"@(?:org\.springframework\.boot\.autoconfigure\.)?SpringBootApplication\b", body
                ):
                    problems.append(f"R5：启动类必须属于服务模块，{relative}")
                if re.search(r"\bvar\s+[\w$]+\s*(?:=|:|,|\))", body):
                    problems.append(f"生产代码禁止使用 var，{relative}")
                if relative not in JACKSON2_READERS and re.search(r"\bcom\.fasterxml\.jackson\.(?!annotation\.)", body):
                    problems.append(f"新增 JSON 实现使用 Jackson 3，{relative}")
    return problems


def run_enforcer(executable: list[str], pom: Path, root: Path) -> subprocess.CompletedProcess:
    command = [*executable, "-B", "-ntp", "-f", str(pom.relative_to(root)), "validate"]
    return subprocess.run(
        command,
        cwd=root,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        timeout=180,
        check=False,
    )


def exercise_optional_dependency(executable: list[str], root: Path, scratch: Path) -> None:
    # bannedDependencies 看不到 optional 标记。从消费者侧验证真实 Maven 依赖图：
    # 同一 Starter 的 Redis 能力 optional 时不可见，改成非 optional 后 Enforcer 必须拦截。
    from xml.sax.saxutils import escape

    parent = escape((root / "lucidx-parent/pom.xml").as_posix())
    version = text(ET.parse(root / "pom.xml").getroot(), "m:parent/m:version")
    header = f"""<project xmlns="{NS["m"]}"><modelVersion>4.0.0</modelVersion>
        <parent><groupId>com.lucidx</groupId><artifactId>lucidx-parent</artifactId>
        <version>{version}</version><relativePath>{parent}</relativePath></parent>"""
    for directory in ("starter", "consumer"):
        (scratch / directory).mkdir()
    reactor = scratch / "pom.xml"
    reactor.write_text(
        header
        + """
        <artifactId>r3-scenario</artifactId><packaging>pom</packaging>
        <modules><module>starter</module><module>consumer</module></modules></project>""",
        encoding="utf-8",
    )
    (scratch / "consumer/pom.xml").write_text(
        header
        + f"""
        <artifactId>r3-consumer</artifactId>
        <dependencies><dependency><groupId>com.lucidx</groupId><artifactId>r3-starter</artifactId>
        <version>{version}</version><type>pom</type></dependency></dependencies>
        <build><plugins><plugin><groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-enforcer-plugin</artifactId><executions><execution><id>verify-r3</id>
        <goals><goal>enforce</goal></goals><configuration><rules><bannedDependencies>
        <message>R3: unexpected Redis capability</message>
        <excludes><exclude>org.springframework.data:spring-data-redis</exclude></excludes>
        </bannedDependencies></rules></configuration></execution></executions></plugin></plugins></build>
        </project>""",
        encoding="utf-8",
    )
    for optional in ("true", "false"):
        (scratch / "starter/pom.xml").write_text(
            header
            + f"""
            <artifactId>r3-starter</artifactId><packaging>pom</packaging>
            <dependencyManagement><dependencies><dependency><groupId>com.lucidx</groupId>
            <artifactId>lucidx-dependencies</artifactId><version>{version}</version>
            <type>pom</type><scope>import</scope></dependency></dependencies></dependencyManagement>
            <dependencies><dependency><groupId>org.springframework.data</groupId>
            <artifactId>spring-data-redis</artifactId><optional>{optional}</optional></dependency></dependencies>
            </project>""",
            encoding="utf-8",
        )
        result = run_enforcer(executable, reactor, root)
        if optional == "true" and result.returncode == 0:
            continue
        if (
            optional == "false"
            and result.returncode != 0
            and "R3:" in result.stdout
            and "banned" in result.stdout.lower()
            and "spring-data-redis" in result.stdout
        ):
            continue
        raise ValueError(f"R3 optional={optional} 消费者验证失败：{result.stdout[-1800:]}")
    print("已验证 R3 正反场景：Starter 传递 Redis 能力")


def exercise_enforcer(root: Path) -> None:
    executable = maven_command()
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
            result = run_enforcer(executable, target, root)
            if not (
                result.returncode != 0
                and rule in result.stdout
                and "banned" in result.stdout.lower()
                and artifact in result.stdout
            ):
                raise ValueError(
                    f"Enforcer 负向场景未产生预期规则失败：{module} -> {artifact}，exit={result.returncode}"
                )
            print(f"已验证 {rule} 负向场景：{module} -> {artifact}")
        exercise_optional_dependency(executable, root, Path(temporary))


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
