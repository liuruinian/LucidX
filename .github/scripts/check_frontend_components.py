"""Verify that menu component paths registered in SQL exist in the Vue frontend."""

from pathlib import Path
import re
import sys

from check_build_policy import DEFAULT_ROOT


COMPONENT = re.compile(r"['\"]((?:system|extensions)/[a-z0-9_/-]+)['\"]")


def component_paths(root: Path) -> list[tuple[str, Path]]:
    found: list[tuple[str, Path]] = []
    for sql in sorted((root / "lucidx-deploy/sql/seed").rglob("*.sql")):
        text = sql.read_text(encoding="utf-8")
        for match in COMPONENT.finditer(text):
            found.append((match.group(1), sql))
    return found


def check_frontend_components(root: Path) -> list[str]:
    views = root / "lucidx-fe/src/views"
    problems: list[str] = []
    for component, source in component_paths(root):
        candidates = [views / f"{component}.vue", views / component / "index.vue"]
        if not any(candidate.is_file() for candidate in candidates):
            problems.append(f"{source.relative_to(root)} 引用的前端组件不存在: {component}")
    return problems


if __name__ == "__main__":
    failures = check_frontend_components(DEFAULT_ROOT)
    print("\n".join(failures) if failures else "SQL 资源组件路径与前端页面一致")
    sys.exit(bool(failures))
