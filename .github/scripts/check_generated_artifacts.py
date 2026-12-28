"""Verify the CLI, golden hashes and file ownership. All mutation tests run outside the checkout."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

from check_pom_style import check as check_pom_style
from check_test_reports import parse_junit
from check_yaml_style import check as check_yaml_style
from project_maven import maven_command

ROOT = Path(__file__).resolve().parents[2]
JAR = ROOT / "lucidx-tooling/lucidx-codegen/target/lucidx-codegen.jar"
SPEC = ROOT / "docs/codegen/asset.json"
GOLDEN = ROOT / "docs/codegen/golden/asset.sha256.json"
SOURCE = "lucidx-services/lucidx-system/src/main/java/com/lucidx/system/"
CONTROLLER = SOURCE + "adapter/web/AssetController.java"
MANUAL = (
    SOURCE + "domain/model/entity/AssetRules.java",
    "lucidx-fe/src/views/system/asset/AssetTools.vue",
    "lucidx-deploy/sql/migration/V10__demo_asset.sql",
    "lucidx-deploy/sql/seed/R__demo_asset_resource_seed.sql",
)


def standalone_governance_files(domain: str) -> tuple[str, ...]:
    return (
        f"lucidx-api/lucidx-api-{domain}/pom.xml",
        f"lucidx-services/lucidx-{domain}/pom.xml",
        f"lucidx-services/lucidx-{domain}/src/main/resources/application.yaml",
    )


STANDALONE_GOVERNANCE_FILES = standalone_governance_files("stock")


def invoke(root: Path, command: str, *flags: str, spec: Path = SPEC, expect_failure: bool = False):
    result = subprocess.run(
        ["java", "-jar", str(JAR), command, "--root", str(root), "--spec", str(spec), *flags],
        capture_output=True,
        text=True,
        encoding="utf-8",
        timeout=60,
    )
    if result.returncode != int(expect_failure):
        raise ValueError(f"{command} 退出码 {result.returncode}\n{result.stdout}\n{result.stderr}")
    return result.stdout


def fingerprints(root: Path):
    return {
        path.relative_to(root).as_posix(): hashlib.sha256(path.read_bytes()).hexdigest()
        for path in sorted(root.rglob("*"))
        if path.is_file() and path != root / "pom.xml"
    }


def compare(expected, observed):
    changed = sorted(name for name in set(expected) | set(observed) if expected.get(name) != observed.get(name))
    if changed:
        raise ValueError("输出不一致 · " + ", ".join(changed))


def validate_generated_governance(root: Path, paths) -> None:
    selected = []
    for name in paths:
        _safe_relative_path(root, name)
        if Path(name).name == "pom.xml" or Path(name).suffix in {".yml", ".yaml"}:
            selected.append(name)
    if not selected:
        return
    with tempfile.TemporaryDirectory(prefix="lucidx-generated-governance-") as temporary:
        staging = Path(temporary)
        for name in selected:
            source = _safe_relative_path(root, name)
            if not source.is_file():
                raise ValueError(f"生成文件缺失或已越界 · {name}")
            destination = _safe_relative_path(staging, name)
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, destination)
        problems = [*check_pom_style(staging), *check_yaml_style(staging)]
        if problems:
            raise ValueError("生成文件不符合工程门禁 · " + " | ".join(problems))


def _safe_relative_path(root: Path, name: str) -> Path:
    if (
        not re.fullmatch(r"[A-Za-z0-9_./-]+", name)
        or ".." in name.split("/")
        or name.startswith("/")
        or Path(name).is_absolute()
    ):
        raise ValueError(f"不安全的 golden 路径 · {name}")
    candidate = root / name
    if candidate.is_symlink() or not candidate.resolve().is_relative_to(root.resolve()):
        raise ValueError(f"不安全的 golden 路径 · {name}")
    return candidate


def assert_installed(root: Path, expected):
    for name in expected:
        output = _safe_relative_path(root, name)
        if not output.resolve().is_relative_to(root.resolve()) or not output.is_file():
            raise ValueError(f"生成文件缺失或已越界 · {name}")


def prove_preservation(root: Path, manual, generate):
    original = {name: (root / name).read_bytes() for name in manual}
    try:
        for name, content in original.items():
            path = root / name
            marker = b"-- edited" if path.suffix == ".sql" else b"// edited"
            path.write_bytes(content + marker + b"\n")
        expected = fingerprints(root)
        generate()
        compare(expected, fingerprints(root))
    finally:
        for name, content in original.items():
            (root / name).write_bytes(content)


def verify_fresh(root: Path, golden):
    (root / "pom.xml").write_text("<project/>", encoding="utf-8")
    for name in ("migration", "seed"):
        (root / "lucidx-deploy" / "sql" / name).mkdir(parents=True)

    invoke(root, "validate")
    invoke(root, "plan")
    invoke(root, "generate")
    compare({}, fingerprints(root))
    invoke(root, "generate", "--write")
    compare(golden, fingerprints(root))
    validate_generated_governance(root, golden)

    invoke(root, "generate", "--write")
    compare(golden, fingerprints(root))
    invoke(root, "check")
    controller = root / CONTROLLER
    with controller.open("a", encoding="utf-8") as file:
        file.write("// accidental change\n")

    invoke(root, "check", expect_failure=True)
    invoke(root, "generate", "--write", expect_failure=True)
    invoke(root, "generate", "--write", "--update-generated")
    compare(golden, fingerprints(root))
    prove_preservation(root, MANUAL, lambda: invoke(root, "generate", "--write", "--update-generated"))
    if (root / "pom.xml").read_text(encoding="utf-8") != "<project/>":
        raise ValueError("根 POM 被静默修改")


def replace_once(path: Path, match: str, replacement: str):
    content = path.read_text(encoding="utf-8")
    if content.count(match) != 1:
        raise ValueError(f"无法安全登记示例模块 · {path.name}")
    path.write_text(content.replace(match, replacement), encoding="utf-8", newline="\n")


def register_scaffold(root: Path):
    """Perform the documented manual steps only in our throwaway integration checkout."""
    if (
        root.resolve().parent != Path(tempfile.gettempdir()).resolve()
        or not root.name.startswith("lucidx-codegen-")
        or root.resolve() == ROOT
    ):
        raise ValueError("脚手架登记只能在隔离的临时副本进行")

    modules = (
        "        <module>lucidx-api/lucidx-api-stock</module>\n        <module>lucidx-services/lucidx-stock</module>\n"
    )
    replace_once(root / "pom.xml", "    </modules>", modules + "    </modules>")
    dependencies = "".join(
        f"""            <dependency>
                <groupId>com.lucidx</groupId>
                <artifactId>{artifact}</artifactId>
                <version>${{project.version}}</version>
            </dependency>
"""
        for artifact in ("lucidx-api-stock", "lucidx-stock")
    )
    end = "        </dependencies>\n    </dependencyManagement>"
    replace_once(root / "lucidx-dependencies/pom.xml", end, dependencies + end)
    end = "    </dependencies>\n\n    <build>"
    replace_once(
        root / "lucidx-services/lucidx-system/pom.xml",
        end,
        """        <dependency>
            <groupId>com.lucidx</groupId>
            <artifactId>lucidx-api-stock</artifactId>
        </dependency>
"""
        + end,
    )
    config = root / SOURCE / "infrastructure/config/StockRegistrationConfiguration.java"
    with config.open("x", encoding="utf-8", newline="\n") as source:
        source.write("""package com.lucidx.system.infrastructure.config;
import org.springframework.context.annotation.Configuration;

import com.lucidx.api.stock.StockRegistration;

@Configuration(proxyBeanMethods = false)
public class StockRegistrationConfiguration extends StockRegistration {
}
""")


def verify_standalone(root: Path):
    sources = (
        subprocess.check_output(["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"], cwd=ROOT)
        .decode("utf-8")
        .split("\x00")
    )
    generated = json.loads(GOLDEN.read_text(encoding="utf-8"))
    for name in sources:
        if not name or not name.startswith(("lucidx-", "pom.xml", "docs/codegen/")):
            continue
        if name.startswith("lucidx-fe/") and name not in generated:
            continue
        if name.startswith("lucidx-deploy/") and not name.startswith("lucidx-deploy/sql/"):
            continue
        source = ROOT / name
        if not source.is_file():
            continue
        if source.is_symlink() or not source.resolve().is_relative_to(ROOT):
            raise ValueError(f"源码不允许外部链接 · {name}")
        destination = root / name
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, destination)

    if not (root / CONTROLLER).exists():
        invoke(root, "generate", "--write")
    invoke(root, "check")
    stock = json.loads(SPEC.read_text(encoding="utf-8"))
    stock.update(
        service="stock",
        packageName="com.lucidx.stock",
        standalone=True,
        entity="Stock",
        domain="stock",
        label="库存",
        table="lx_demo_stock",
        route="/stock/stock",
        component="stock/stock/index",
        migrationVersion=990001,
        resourceIds=[88100000, 88100099],
    )
    manifest = root / "stock.json"
    manifest.write_text(json.dumps(stock), encoding="utf-8")
    invoke(root, "generate", "--write", spec=manifest)
    invoke(root, "check", spec=manifest)
    validate_generated_governance(root, STANDALONE_GOVERNANCE_FILES)
    register_scaffold(root)
    subprocess.run(
        [
            *maven_command(),
            "-B",
            "-ntp",
            "-pl",
            "lucidx-services/lucidx-stock,lucidx-services/lucidx-system",
            "-am",
            "clean",
            "verify",
            "-Dlucidx.testcontainers=true",
        ],
        cwd=root,
        check=True,
    )
    for module in ("lucidx-api/lucidx-api-stock", "lucidx-services/lucidx-stock", "lucidx-services/lucidx-system"):
        files = (root / module / "target/surefire-reports").glob("TEST-*.xml")
        suites = [suite for path in files for suite in parse_junit(path)]
        if not suites or any(suite.skipped or suite.failures or suite.errors for suite in suites):
            raise ValueError(f"脚手架测试报告缺失或含失败、跳过 · {module}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    actions = parser.add_mutually_exclusive_group()
    actions.add_argument("--write-example", action="store_true", help="在空白 CI 副本创建示例")
    actions.add_argument("--require-installed", action="store_true", help="要求已接入的示例完整且无 A 类漂移")
    parser.add_argument("--standalone", action="store_true", help="临时登记独立服务并执行真实集成构建")
    options = parser.parse_args()
    golden = json.loads(GOLDEN.read_text(encoding="utf-8"))
    with tempfile.TemporaryDirectory(prefix="lucidx-codegen-") as temporary:
        verify_fresh(Path(temporary), golden)
    invoke(ROOT, "validate")
    if options.write_example:
        invoke(ROOT, "generate", "--write")
    if options.require_installed or options.write_example or any((ROOT / name).exists() for name in golden):
        assert_installed(ROOT, golden)
        invoke(ROOT, "check")
    if options.standalone:
        with tempfile.TemporaryDirectory(prefix="lucidx-codegen-") as temporary:
            verify_standalone(Path(temporary))
    print(f"已验证 {len(golden)} 个文件的生成结果、幂等性、漂移与人工所有权")


if __name__ == "__main__":
    main()
