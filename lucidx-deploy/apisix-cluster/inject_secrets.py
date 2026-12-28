"""Supply local APISIX demo secrets to kubectl on stdin. No generated secret files."""

import base64
import json
import os
import re
import subprocess
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parent
REQUIRED = ("APISIX_ADMIN_KEY", "APISIX_DASHBOARD_PASSWORD", "APISIX_DASHBOARD_SECRET", "GRAFANA_ADMIN_PASSWORD")


def render(env):
    for name in REQUIRED:
        if not re.fullmatch(r"[0-9a-zA-Z_-]{32,96}", env.get(name) or ""):
            raise ValueError(f"{name} must contain 32..96 base64url characters")
    if len({env[name] for name in REQUIRED}) != len(REQUIRED):
        raise ValueError("Credentials must be distinct")
    docs = list(yaml.safe_load_all((ROOT / "01-secret.yaml").read_text(encoding="utf-8")))
    docs.append(yaml.safe_load((ROOT / "dashboard-secret.yaml").read_text(encoding="utf-8")))
    for doc in docs:
        if doc.get("kind") != "Secret" or doc["metadata"]["namespace"] != "apisix":
            raise ValueError("Expected an apisix Secret")
        data = {}
        for key, template in doc.pop("stringData").items():
            for name in REQUIRED:
                template = template.replace("${" + name + "}", env[name])
            if "${" in template:
                raise ValueError("Unresolved Secret placeholder")
            data[key] = base64.b64encode(template.encode()).decode()
        doc["data"] = data
    return {"apiVersion": "v1", "kind": "List", "items": docs}


def apply(env):
    body = json.dumps(render(env))
    result = subprocess.run(
        ["kubectl", "apply", "--server-side", "--field-manager=lucidx", "-f", "-"],
        input=body,
        capture_output=True,
        text=True,
        timeout=60,
    )
    if result.returncode:
        raise RuntimeError("Secret installation failed. Check namespace, RBAC and field ownership.")


if __name__ == "__main__":
    try:
        if sys.argv[1:] == ["--apply"]:
            apply(os.environ)
        elif sys.argv[1:] == ["--check"]:
            render(os.environ)
        else:
            raise ValueError("Choose --check or --apply")
    except (ValueError, RuntimeError) as error:
        sys.exit(str(error))
