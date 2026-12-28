"""Supply-chain preflight must fail closed on unpinned tools or bypassed delivery gates."""

import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import check_supply_chain
import yaml


class SupplyChainTest(unittest.TestCase):
    def write_installer(self, root: Path, *, digest: str = "a" * 64):
        path = root / ".github/scripts/install-supply.sh"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(
            "#!/usr/bin/env bash\n"
            "set -euo pipefail\n"
            "install_tool() {\n"
            "  curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \"$1\" -o \"$2\"\n"
            '  printf \'%s  %s\\n\' "$3" "$2" | sha256sum --check --status\n'
            "}\n"
            f"install_tool syft {digest} anchore/syft/releases/download/v1.58.0/syft_1.58.0_linux_amd64.tar.gz\n"
            f"install_tool grype {digest} anchore/grype/releases/download/v0.124.0/grype_0.124.0_linux_amd64.tar.gz\n"
            f"install_tool trivy {digest} aquasecurity/trivy/releases/download/v0.77.0/trivy_0.77.0_Linux-64bit.tar.gz\n"
            f"install_tool actionlint {digest} rhysd/actionlint/releases/download/v1.7.12/actionlint_1.7.12_linux_amd64.tar.gz\n",
            encoding="utf-8",
        )
        return path

    def write_workflow(self, root: Path):
        path = root / ".github/workflows/delivery.yml"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(
            "name: delivery\n"
            "on: workflow_dispatch\n"
            "permissions:\n  contents: read\n"
            "jobs:\n"
            "  candidate:\n"
            "    environment: private-candidate\n"
            "    permissions:\n      contents: read\n      packages: write\n"
            "    steps:\n"
            "      - run: bash .github/scripts/install-supply.sh\n"
            "      - run: grype db update\n"
            "      - run: trivy image --download-db-only\n"
            "      - run: trivy image --download-java-db-only\n"
            "      - run: python lucidx-deploy/scripts/quickstart.py images\n"
            "      - run: python lucidx-deploy/release/delivery.py --commercial\n"
            "      - run: python lucidx-deploy/release/registry.py\n"
            "  staging:\n"
            "    environment: staging\n"
            "    steps:\n      - run: python lucidx-deploy/k8s/promote.py\n"
            "  canary:\n"
            "    environment: canary\n"
            "    steps:\n      - run: python lucidx-deploy/release/decision.py\n      - run: python lucidx-deploy/k8s/promote.py\n"
            "  production:\n"
            "    environment: production\n"
            "    steps:\n      - run: python lucidx-deploy/release/decision.py\n      - run: python lucidx-deploy/k8s/promote.py\n",
            encoding="utf-8",
        )
        return path

    def test_accepts_pinned_tools_and_protected_delivery_wiring(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            self.write_installer(root)
            self.write_workflow(root)
            check_supply_chain.validate_installer(root)
            check_supply_chain.validate_workflow(root)

    def test_rejects_missing_or_malformed_tool_hash(self):
        for digest in ("", "abc123", "A" * 64):
            with self.subTest(digest=digest), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                self.write_installer(root, digest=digest)
                with self.assertRaises(ValueError):
                    check_supply_chain.validate_installer(root)

    def test_rejects_delivery_without_scan_or_approval_gates(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            path = self.write_workflow(root)
            path.write_text(
                path.read_text(encoding="utf-8").replace("delivery.py --commercial", "echo skipped"), encoding="utf-8"
            )
            with self.assertRaises(ValueError):
                check_supply_chain.validate_workflow(root)

    def test_required_tools_must_be_available_when_requested(self):
        with patch("check_supply_chain.shutil.which", return_value=None):
            with self.assertRaisesRegex(ValueError, "syft"):
                check_supply_chain.validate_tools(require_tools=True)
        with patch("check_supply_chain.shutil.which", side_effect=lambda name: f"/tools/{name}"):
            check_supply_chain.validate_tools(require_tools=True)

    def test_artifact_verification_reuses_existing_release_gates(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            package = root / "distribution"
            evidence = root / "evidence"
            package.mkdir()
            evidence.mkdir()
            (package / "source.json").write_text("{}", encoding="utf-8")
            with (
                patch("check_supply_chain.bundle.verify_sums") as sums,
                patch("check_supply_chain.bundle.verify_source") as source,
                patch("check_supply_chain.verify_local.verify") as local,
            ):
                check_supply_chain.verify_artifacts(package, evidence)
            sums.assert_any_call(package)
            sums.assert_any_call(evidence)
            source.assert_called_once()
            local.assert_called_once_with(package, evidence)

    def test_repository_ci_runs_static_supply_chain_preflight(self):
        root = check_supply_chain.ROOT
        workflow = yaml.safe_load((root / ".github/workflows/ci.yml").read_text(encoding="utf-8"))
        runs = [step.get("run", "") for step in workflow["jobs"]["backend_unit"]["steps"]]
        preflight = [run for run in runs if "check_supply_chain.py" in run]
        self.assertTrue(preflight)
        self.assertTrue(all("--require-tools" not in run for run in preflight))

    def test_protected_delivery_checks_installed_tools_before_scanning(self):
        root = check_supply_chain.ROOT
        workflow = yaml.safe_load((root / ".github/workflows/delivery.yml").read_text(encoding="utf-8"))
        runs = [step.get("run", "") for step in workflow["jobs"]["candidate"]["steps"]]
        combined = "\n".join(runs)
        self.assertLess(combined.index("install-supply.sh"), combined.index("check_supply_chain.py --require-tools"))
        self.assertLess(combined.index("check_supply_chain.py --require-tools"), combined.index("grype db update"))


if __name__ == "__main__":
    unittest.main()
