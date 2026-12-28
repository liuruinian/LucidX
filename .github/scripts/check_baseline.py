"""Check version, module and Nacos contracts against the POMs and actual YAML documents."""

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

import yaml
from check_build_policy import DEFAULT_ROOT, read_modules, text
from check_frontend_components import check_frontend_components


def check_baseline(root: Path) -> list[str]:
    modules = read_modules(root)
    services = [item.artifact for item in modules if item.kind == "service"]
    starters = [item for item in modules if item.kind == "starter"]
    parent = ET.parse(root / "lucidx-parent/pom.xml")
    bom = ET.parse(root / "lucidx-dependencies/pom.xml")
    versions = {
        "JDK": (parent, "java"),
        "Spring Boot": (parent, "spring-boot"),
        "Spring Cloud": (parent, "spring-cloud"),
        "Spring Cloud Alibaba": (parent, "spring-cloud-alibaba"),
        "Nacos": (bom, "nacos-client"),
        "SAS": (bom, "spring-authorization-server"),
        "MyBatis-Plus": (bom, "mybatis-plus"),
    }
    problems = []
    for document in ["README.md", "docs/DDD-COLA架构编程规范.md"]:
        content = (root / document).read_text(encoding="utf-8")
        expected = [f"{len(services)} 个服务", f"{len(starters)} 个 Starter", f"{len(modules) - 1} 个模块"]
        for label, (model, key) in versions.items():
            version = text(model.getroot(), f"m:properties/m:{key}.version")
            if not version:
                raise ValueError(f"POM property missing: {key}.version")
            expected.append(f"{label} {version}")
        for token in [*expected, *services]:
            if token not in content:
                problems.append(f"{document} 缺少当前基线 {token}")

    group = "${NACOS_GROUP:LUCIDX}"
    for service in services:
        app = root / "lucidx-services" / service / "src/main/resources/application.yaml"
        spring = yaml.safe_load(app.read_text(encoding="utf-8"))["spring"]
        nacos = spring["cloud"]["nacos"]
        imports = spring["config"]["import"]
        if (
            spring["application"]["name"] != service
            or nacos["config"]["group"] != group
            or nacos["discovery"]["group"] != group
            or not any(f":{service}.yaml?" in value for value in imports)
        ):
            problems.append(f"{service} 应用名、导入或 Nacos 分组不一致")
        for value in imports:
            if "nacos:" not in value:
                continue
            data_id, _, query = value.split("nacos:", 1)[1].partition("?")
            file = root / "lucidx-deploy/nacos/config" / data_id
            if ("group=" + group) not in query.split("&") or not file.is_file():
                problems.append(f"{service} Nacos 引用失配 {data_id}")
                continue
            config = yaml.safe_load(file.read_text(encoding="utf-8"))
            if data_id == f"{service}.yaml":
                marker = config.get("lucidx", {}).get("smoke", {}).get("marker")
                if marker != f"{data_id}@{group}":
                    problems.append(f"{service} 配置标记错误")
    problems.extend(check_frontend_components(root))
    return problems


if __name__ == "__main__":
    failures = check_baseline(DEFAULT_ROOT)
    print("\n".join(failures) if failures else "POM、文档版本与 Nacos 契约一致")
    sys.exit(bool(failures))
