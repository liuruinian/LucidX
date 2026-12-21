"""在原仓库和临时验证目录中使用同一份受版本控制的 Maven Wrapper。"""

import os
from pathlib import Path


def maven_command() -> list[str]:
    root = Path(__file__).resolve().parents[2]
    script = root / ("mvnw.cmd" if os.name == "nt" else "mvnw")
    if not script.is_file() or script.is_symlink():
        raise ValueError("缺少项目 Maven Wrapper 或脚本路径异常")
    if os.name == "nt":
        return [str(script)]
    return ["sh", str(script)]
