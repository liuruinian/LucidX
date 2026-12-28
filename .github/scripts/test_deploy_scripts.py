"""Exercise the real PowerShell entry points without building images or contacting a deployed stack."""

import http.server
import os
import shutil
import subprocess
import tempfile
import threading
import unittest
from pathlib import Path

from check_build_policy import DEFAULT_ROOT


class DeploymentTest(unittest.TestCase):
    def test_image_entry_uses_project_wrapper_before_compiling_from_a_clean_copy(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            scripts = root / "lucidx-deploy/scripts"
            scripts.mkdir(parents=True)
            entry = scripts / "Build-LxImages.ps1"
            for name in ("Build-LxImages.ps1", "LxBuild.ps1", "lucidx.py", "build_images.py"):
                shutil.copy(DEFAULT_ROOT / "lucidx-deploy/scripts" / name, scripts)
            tools = root / ".github/scripts"
            tools.mkdir(parents=True)
            shutil.copy(DEFAULT_ROOT / ".github/scripts/project_maven.py", tools)
            shutil.copy(DEFAULT_ROOT / "pom.xml", root)
            capture = root / "invoked.txt"
            wrapper = root / ("mvnw.cmd" if os.name == "nt" else "mvnw")
            wrapper.write_text(
                "@echo %*>>invoked.txt\n@exit /b 0\n"
                if os.name == "nt"
                else '#!/bin/sh\nprintf "%s\\n" "$*" >> invoked.txt\n',
                encoding="ascii",
            )
            wrapper.chmod(0o755)
            executable = shutil.which("pwsh")
            result = subprocess.run(
                [executable, "-NoProfile", "-NonInteractive", "-File", str(entry)],
                cwd=root,
                env={
                    **os.environ,
                    "PATH": str(root) + os.pathsep + os.environ.get("PATH", ""),
                    "MAVEN_HOME": "",
                },
                capture_output=True,
                timeout=30,
            )
            self.assertNotEqual(result.returncode, 0)  # Deliberately missing the four JARs.
            self.assertTrue(capture.exists())
            commands = capture.read_text(encoding="ascii").splitlines()
            self.assertEqual(3, len(commands))
            self.assertIn("lucidx-parent/pom.xml", commands[0])
            self.assertIn("lucidx-dependencies/pom.xml", commands[1])
            self.assertIn("clean package", commands[2])

    def run_script(self, script, *args, env=None):
        result = subprocess.run(
            ["pwsh", "-NoProfile", "-NonInteractive", "-File", str(script), *args],
            cwd=DEFAULT_ROOT,
            env=env,
            capture_output=True,
            text=True,
            timeout=30,
            encoding="utf-8",
            errors="replace",
            check=False,
        )
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        return result.stdout

    def test_image_preview_resolves_parent_version_and_explicit_tag(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            scripts = root / "lucidx-deploy/scripts"
            scripts.mkdir(parents=True)
            entry = scripts / "Build-LxImages.ps1"
            for source in (DEFAULT_ROOT / "lucidx-deploy/scripts").glob("*.ps1"):
                shutil.copy(source, scripts)
            for name in ("lucidx.py", "build_images.py"):
                shutil.copy(DEFAULT_ROOT / "lucidx-deploy/scripts" / name, scripts)
            (root / "pom.xml").write_text(
                '<project xmlns="http://maven.apache.org/POM/4.0.0">'
                "<parent><version>4.5.7</version></parent></project>",
                encoding="utf-8",
            )
            output = self.run_script(entry, "-Plan", "-Version", "rc-2", "-Registry", "example.test")
            for name in ("gateway", "auth", "system", "bff"):
                self.assertIn(f"lucidx-{name}/target/lucidx-{name}-4.5.7.jar", output)
                self.assertIn(f"example.test/lucidx-{name}:rc-2", output)

    def test_health_uses_port_arguments_before_environment(self):
        seen = []

        class Handler(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                seen.append(self.path)
                self.send_response(200)
                body = b'{"status":"UP"}'
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, *args):
                pass

        with http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler) as httpd:
            thread = threading.Thread(target=httpd.serve_forever, daemon=True)
            thread.start()
            try:
                port = str(httpd.server_port)
                env = {
                    **os.environ,
                    "LUCIDX_GATEWAY_PORT": port,
                    "LUCIDX_SYSTEM_PORT": port,
                    "LUCIDX_AUTH_PORT": port,
                    "LUCIDX_BFF_PORT": "1",
                }
                self.run_script(
                    DEFAULT_ROOT / "lucidx-deploy/scripts/Test-LxHealth.ps1",
                    "-BffPort",
                    port,
                    "-Attempts",
                    "1",
                    env=env,
                )
            finally:
                httpd.shutdown()
                thread.join()
        self.assertEqual(["/actuator/health"] * 4, seen)


if __name__ == "__main__":
    unittest.main()
