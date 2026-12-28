"""检查真实测试执行、必需用例与 JaCoCo 覆盖率，防止跳过测试产生绿灯。"""

from __future__ import annotations

import argparse
import ast
import hashlib
import json
import re
import subprocess
import xml.etree.ElementTree as ET
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path

from check_build_policy import DEFAULT_ROOT, read_modules


@dataclass
class Suite:
    names: set[str]
    tests: int
    skipped: int
    failures: int
    errors: int


def local_name(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def number(element: ET.Element, name: str, default: int = 0) -> int:
    value = int(element.get(name, str(default)))
    if value < 0:
        raise ValueError(f"报告计数不能为负数：{name}")
    return value


def parse_xml(path: Path, jacoco: bool = False) -> ET.Element:
    body = path.read_text(encoding="utf-8")
    if jacoco:
        # JaCoCo 标准报告带外部 DTD；只移除标准声明，不加载外部资源。
        body = re.sub(
            r'<!DOCTYPE\s+report\s+PUBLIC\s+"-//JACOCO//DTD Report 1\.1//EN"\s+"report\.dtd"\s*>',
            "",
            body,
            count=1,
        )
    if re.search(r"<!DOCTYPE|<!ENTITY", body):
        raise ValueError(f"报告不允许 DTD 或实体声明：{path.name}")
    return ET.fromstring(body)


def parse_junit(path: Path) -> list[Suite]:
    root = parse_xml(path)
    result = []
    for node in root.iter():
        if local_name(node.tag) != "testsuite":
            continue
        if any(local_name(child.tag) == "testsuite" for child in node):
            continue
        cases = [child for child in node if local_name(child.tag) == "testcase"]
        tests = number(node, "tests", len(cases))
        if tests != len(cases):
            # Surefire 会把 @Nested 用例平铺到外层 XML，但外层计数只统计自身方法。
            owner = node.get("name", "")
            own_cases = [case for case in cases if case.get("classname", owner) == owner]
            nested_only = owner and all(
                case.get("classname", owner) == owner or case.get("classname", "").startswith(owner + "$")
                for case in cases
            )
            if tests != len(own_cases) or not nested_only:
                raise ValueError(f"报告 tests 与 testcase 数量不一致：{path.name}")
            tests = len(cases)
        counts = defaultdict(int)
        names = {node.get("name", "")}
        for case in cases:
            names.add(case.get("classname", ""))
            for child in case:
                counts[local_name(child.tag)] += 1
        result.append(
            Suite(
                names - {""},
                tests,
                max(number(node, "skipped"), counts["skipped"]),
                max(number(node, "failures"), counts["failure"]),
                max(number(node, "errors"), counts["error"]),
            )
        )
    if not result:
        raise ValueError(f"报告没有 testsuite：{path.name}")
    return result


def build_path(root: Path, module: Path, directory: str) -> Path:
    value = Path(directory)
    if value.is_absolute() or not value.parts or ".." in value.parts:
        raise ValueError("构建目录必须为模块内相对路径")
    path = (root / module / value).resolve()
    if not path.is_relative_to((root / module).resolve()):
        raise ValueError("构建目录超出模块范围")
    return path


def check_reports(root: Path, mode: str, config: dict, directory: str = "target") -> list[Suite]:
    all_suites = []
    for module in read_modules(root):
        if module.packaging == "pom":
            continue
        reports = sorted((build_path(root, module.path, directory) / "surefire-reports").glob("TEST-*.xml"))
        if not reports:
            raise ValueError(f"模块没有测试报告：{module.path.as_posix()}")
        suites = [suite for path in reports for suite in parse_junit(path)]
        if any(suite.failures or suite.errors for suite in suites):
            raise ValueError(f"模块存在失败或异常测试：{module.path.as_posix()}")
        if sum(suite.tests - suite.skipped for suite in suites) <= 0:
            raise ValueError(f"模块没有实际执行测试：{module.path.as_posix()}")
        if mode == "integration" and any(suite.skipped for suite in suites):
            raise ValueError(f"完整集成构建不得跳过测试：{module.path.as_posix()}")
        all_suites.extend(suites)
    required = list(config["requiredUnitSuites"])
    if mode == "integration":
        required.extend(config["requiredIntegrationSuites"])
    for name in required:
        matches = [suite for suite in all_suites if name in suite.names]
        if not matches or not any(suite.tests > suite.skipped for suite in matches):
            raise ValueError(f"必需测试未执行：{name}")
    return all_suites


def write_evidence(destination: Path, root: Path, mode: str, directory: str, checked: list[Suite] | None) -> None:
    """只保留计数、报告相对路径和摘要，不复制 XML 中的属性、环境和标准输出。"""

    def reference(path):
        if path.resolve() != path:
            raise ValueError("测试报告不能引用外部文件")
        with path.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        return {"path": path.relative_to(root).as_posix(), "sha256": digest}

    def totals(items):
        return {key: sum(getattr(item, key) for item in items) for key in ("tests", "skipped", "failures", "errors")}

    modules, reports, observed = [], [], []
    for module in read_modules(root):
        if module.packaging == "pom":
            continue
        target = build_path(root, module.path, directory)
        suites = []
        for path in sorted((target / "surefire-reports").glob("TEST-*.xml")):
            digest = reference(path)
            entries = parse_junit(path)
            if digest != reference(path):
                raise ValueError("归档时测试报告已变更")
            reports.append({**digest, **totals(entries)})
            suites.extend(entries)
        observed.extend(suites)
        item = {"name": module.path.as_posix(), **totals(suites)}
        jacoco = target / "site/jacoco/jacoco.xml"
        if jacoco.is_file():
            digest = reference(jacoco)
            counters = []
            for row in parse_xml(jacoco, True).findall("counter"):
                if row.get("type") not in {"INSTRUCTION", "BRANCH", "LINE", "COMPLEXITY", "METHOD", "CLASS"}:
                    raise ValueError("未知 JaCoCo 计数类型")
                counters.append(
                    {
                        "type": row.attrib["type"],
                        "covered": str(number(row, "covered")),
                        "missed": str(number(row, "missed")),
                    }
                )
            if digest != reference(jacoco):
                raise ValueError("归档时覆盖率报告已变更")
            item["coverage"] = {**digest, "counters": counters}
        modules.append(item)
    if checked is not None and (not observed or observed != checked):
        raise ValueError("归档与已校验用例不符")
    data = {
        "mode": mode,
        "passed": checked is not None,
        "modules": modules,
        "suites": reports,
        "totals": totals(observed),
    }
    with destination.open("x", encoding="utf-8", newline="\n") as stream:
        json.dump(data, stream, indent=2, ensure_ascii=False)
        stream.write("\n")


def line_counter(element: ET.Element) -> tuple[int, int]:
    for child in element:
        if local_name(child.tag) == "counter" and child.get("type") == "LINE":
            return number(child, "covered"), number(child, "missed")
    return 0, 0


def check_ratio(label: str, covered: int, missed: int, minimum: float) -> None:
    if covered + missed == 0:
        return
    ratio = covered / (covered + missed)
    print(f"{label}行覆盖率：{ratio:.1%}，门槛 {minimum:.0%}")
    if ratio + 1e-12 < minimum:
        raise ValueError(f"{label}行覆盖率未达标")


def read_coverage(root: Path, config: dict, directory: str = "target") -> dict[str, dict[int, bool]]:
    source_lines = {}
    for module in read_modules(root):
        if module.packaging == "pom":
            continue
        path = build_path(root, module.path, directory) / "site/jacoco/jacoco.xml"
        if not path.exists():
            raise ValueError(f"模块缺少 JaCoCo 报告：{module.path.as_posix()}")
        report = parse_xml(path, jacoco=True)
        if module.kind == "common":
            covered, missed = line_counter(report)
            check_ratio(module.artifact + " common ", covered, missed, config["lineCoverage"]["common"])
        domain_covered = domain_missed = 0
        for package in report.findall("package"):
            package_name = package.get("name", "")
            if "/domain/" in "/" + package_name + "/":
                covered, missed = line_counter(package)
                domain_covered += covered
                domain_missed += missed
            for source in package.findall("sourcefile"):
                relative = (module.path / "src/main/java" / package_name / source.attrib["name"]).as_posix()
                source_lines[relative] = {
                    number(line, "nr"): number(line, "ci") > 0
                    for line in source.findall("line")
                    if number(line, "ci") + number(line, "mi") > 0
                }
        check_ratio(module.artifact + " domain ", domain_covered, domain_missed, config["lineCoverage"]["domain"])
    return source_lines


def parse_patch(body: str) -> dict[str, set[int]]:
    result = defaultdict(set)
    current = ""
    for line in body.splitlines():
        if line.startswith("+++ "):
            header = line[4:]
            if header.startswith('"'):
                try:
                    header = ast.literal_eval(header)
                except (SyntaxError, ValueError) as error:
                    raise ValueError("Git 差异路径格式无效") from error
            current = header[2:] if header.startswith("b/") else ""
        elif current and "/src/main/java/" in current:
            match = re.match(r"@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@", line)
            if match:
                start = int(match.group(1))
                count = int(match.group(2)) if match.group(2) is not None else 1
                result[current].update(range(start, start + count))
    return dict(result)


def git(root: Path, *arguments: str) -> str:
    result = subprocess.run(
        ["git", "-c", "core.quotepath=false", *arguments],
        cwd=root,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
        check=False,
    )
    if result.returncode:
        raise ValueError("Git 基线或差异读取失败")
    return result.stdout


def changed_lines(root: Path, base: str) -> dict[str, set[int]]:
    if base.startswith("-"):
        raise ValueError("非法 Git 基线")
    if base and set(base) == {"0"}:
        result = subprocess.run(
            ["git", "hash-object", "-t", "tree", "--stdin"],
            cwd=root,
            input="",
            capture_output=True,
            text=True,
            check=True,
        )
        base = result.stdout.strip()
    else:
        base = git(root, "rev-parse", "--verify", (base or "HEAD") + "^{commit}").strip()
    result = parse_patch(git(root, "diff", "--no-ext-diff", "--unified=0", "--diff-filter=ACMR", base, "--", "*.java"))
    for file in git(root, "ls-files", "--others", "--exclude-standard", "--", "*.java").splitlines():
        if "/src/main/java/" in file:
            result[file] = set(range(1, len((root / file).read_text(encoding="utf-8").splitlines()) + 1))
    return result


def check_changed_coverage(changes: dict[str, set[int]], sources: dict[str, dict[int, bool]], minimum: float) -> None:
    covered = missed = 0
    for file, lines in changes.items():
        if Path(file).name in {"package-info.java", "module-info.java"} or not lines:
            continue
        if file not in sources:
            raise ValueError(f"改动源文件没有覆盖率映射，请核对模块与编译：{file}")
        for line in lines:
            if line in sources[file]:
                if sources[file][line]:
                    covered += 1
                else:
                    missed += 1
    if covered + missed == 0:
        print("没有改动的 Java 可执行行，增量覆盖率不计分")
    check_ratio("改动代码 ", covered, missed, minimum)


def load_config(path: Path) -> dict:
    config = json.loads(path.read_text(encoding="utf-8"))
    for key in ["requiredUnitSuites", "requiredIntegrationSuites"]:
        if (
            not isinstance(config.get(key), list)
            or not config[key]
            or not all(isinstance(value, str) and value.strip() for value in config[key])
        ):
            raise ValueError(f"必需测试清单无效：{key}")
    for key in ["common", "domain", "changed"]:
        value = config.get("lineCoverage", {}).get(key)
        if not isinstance(value, (int, float)) or not 0 < value <= 1:
            raise ValueError(f"覆盖率门槛无效：{key}")
    return config


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=DEFAULT_ROOT)
    parser.add_argument("--mode", choices=["unit", "integration"], required=True)
    parser.add_argument("--coverage", action="store_true")
    parser.add_argument("--base", default="")
    parser.add_argument("--build-directory", default="target")
    parser.add_argument("--evidence", type=Path, help="在指定的新文件保存脱敏 XML 摘要")
    args = parser.parse_args()
    try:
        root = args.root.resolve()
        config = load_config(root / ".github/test-gates.json")
        suites = check_reports(root, args.mode, config, args.build_directory)
        if args.coverage:
            sources = read_coverage(root, config, args.build_directory)
            check_changed_coverage(changed_lines(root, args.base), sources, config["lineCoverage"]["changed"])
        if args.evidence:
            write_evidence(args.evidence, root, args.mode, args.build_directory, suites)
        total = sum(suite.tests for suite in suites)
        skipped = sum(suite.skipped for suite in suites)
        print(f"测试报告门禁通过：{total} 个用例，{skipped} 个跳过，模式 {args.mode}")
        return 0
    except (OSError, ValueError, KeyError, ET.ParseError, subprocess.SubprocessError) as error:
        print(f"测试报告门禁失败：{error}")
        if args.evidence and not args.evidence.exists():
            try:
                write_evidence(args.evidence, args.root.resolve(), args.mode, args.build_directory, None)
            except (OSError, ValueError, KeyError, ET.ParseError, subprocess.SubprocessError) as failure:
                print(f"未生成完整的失败摘要：{type(failure).__name__}")
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
