#!/usr/bin/env bash
# GitHub-hosted Linux amd64. Only execute verified binaries, never an installation script from the network.
set -euo pipefail
: "${RUNNER_TEMP:?use a clean runner}" "${GITHUB_PATH:?missing job path}"
tools=$(mktemp -d "$RUNNER_TEMP/lucidx-tools.XXXXXXXX")

install_tool() {
  local name=$1 digest=$2 asset=$3
  local archive="$tools/$name.tar.gz"
  curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
    --retry 2 --connect-timeout 15 --max-time 240 "https://github.com/$asset" -o "$archive"
  printf '%s  %s\n' "$digest" "$archive" | sha256sum --check --status
  tar -xOzf "$archive" "$name" > "$tools/$name"
  chmod 0755 "$tools/$name"
}

install_tool syft 8bf6b1b9f1cd0b9eaca595f8f4b45f5d2815850a5b0f78d31fac0023772d24e8 \
  anchore/syft/releases/download/v1.58.0/syft_1.58.0_linux_amd64.tar.gz
install_tool grype eac3d7bfde660dcf286c32da3e470e1dd957fe5fe31bf4b32967587b35fb28fe \
  anchore/grype/releases/download/v0.124.0/grype_0.124.0_linux_amd64.tar.gz
install_tool trivy c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6 \
  aquasecurity/trivy/releases/download/v0.77.0/trivy_0.77.0_Linux-64bit.tar.gz
install_tool actionlint 8aca8db96f1b94770f1b0d72b6dddcb1ebb8123cb3712530b08cc387b349a3d8 \
  rhysd/actionlint/releases/download/v1.7.12/actionlint_1.7.12_linux_amd64.tar.gz

printf '%s\n' "$tools" >> "$GITHUB_PATH"
