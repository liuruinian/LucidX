"""Limit disposable rehearsals to local Docker named pipes or Unix sockets."""

import os
import re
import subprocess


def validate(endpoint):
    if not re.fullmatch(r"(?:npipe:////\./pipe/[A-Za-z0-9_.-]+|unix:///[^\r\n]+)", endpoint):
        raise ValueError("Local Docker Desktop pipe or Unix socket required for this rehearsal")


def require():
    if "DOCKER_HOST" in os.environ:
        validate(os.environ["DOCKER_HOST"])
    endpoint = subprocess.run(
        ["docker", "context", "inspect", "--format", "{{.Endpoints.docker.Host}}"],
        check=True,
        capture_output=True,
        text=True,
        timeout=15,
    ).stdout.strip()
    validate(endpoint)
