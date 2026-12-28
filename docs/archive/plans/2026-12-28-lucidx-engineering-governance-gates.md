# LucidX Engineering Governance Gates Implementation Plan

**Status:** Complete
**Owner:** LucidX 项目维护者
**Created:** 2026-12-28
**Updated:** 2026-12-28

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a reproducible engineering baseline and mechanical quality gates for POM, YAML, Python, PowerShell, and Markdown without changing business behavior.

**Architecture:** Keep the existing Maven parent/BOM and quality project. Add focused Python validators with unit tests for POM and YAML rules, pin developer tools in the existing requirements file, and wire all checks into the current CI workflow using the existing baseline SHA convention.

**Tech Stack:** Python 3.13, PyYAML, Ruff, yamllint, PSScriptAnalyzer, markdownlint-cli2, Maven Wrapper, GitHub Actions.

**Spec:** [工程规范化整改基线](../../standards/remediation-baseline.md)

## Global Constraints

- Do not modify business source code, Flyway migrations, API contracts, or generated golden files.
- Do not commit, branch, push, merge, or rewrite Git history unless the user explicitly requests it.
- Keep company-level standards unchanged.
- New checks must be deterministic, offline after dependencies are installed, and covered by unit tests.
- CI must use the real merge base or push baseline for change-scoped checks.
- Generated files remain owned by templates and golden checks.

## Review Focus

- A valid YAML merge override must not be reported as a duplicate key.
- Multi-document Kubernetes and Compose YAML must parse successfully.
- A module POM with a direct dependency version must fail even when the version uses a property.
- A POM with only test dependencies after compile dependencies must pass the scope-order rule.
- Change-scoped checks must ignore unrelated legacy debt while failing new violations.

---

### Task 1: Governance baseline and execution plan

**Files:**

- Create: `docs/standards/remediation-baseline.md`
- Create: `docs/superpowers/plans/2026-12-28-lucidx-engineering-governance-gates.md`

**Interfaces:**

- Produces: the authoritative scope, debt register, ratchet policy, and acceptance commands used by later tasks.

- [x] **Step 1: Write the baseline document**
- [x] **Step 2: Write the implementation plan**
- [x] **Step 3: Verify links and Markdown structure**

### Task 2: POM style gate

**Files:**

- Create: `.github/scripts/check_pom_style.py`
- Create: `.github/scripts/test_check_pom_style.py`
- Modify: `lucidx-dependencies/pom.xml`
- Modify: `lucidx-common/lucidx-core/pom.xml`
- Modify: `lucidx-tooling/lucidx-test-support/pom.xml`
- Modify: `lucidx-services/lucidx-system/pom.xml`
- Modify: `.github/workflows/ci.yml`

**Interfaces:**

- Produces: `check(root: Path, base: str | None = None) -> list[str]`
- Consumes: Git tracked POM paths and the existing CI baseline SHA convention.

- [x] **Step 1: Write failing tests for direct versions, scope order, stale descriptions, and base filtering**
- [x] **Step 2: Run tests and verify expected failures**
- [x] **Step 3: Implement the POM validator**
- [x] **Step 4: Move the three direct dependency versions into BOM management and clean the stale System description**
- [x] **Step 5: Run tests and verify pass**
- [x] **Step 6: Wire the validator into CI**

### Task 3: YAML style and contract gate

**Files:**

- Create: `.github/scripts/check_yaml_style.py`
- Create: `.github/scripts/test_check_yaml_style.py`
- Create: `.yamllint.yml`
- Modify: `.github/workflows/ci.yml`
- Modify: `.github/workflows/delivery.yml`
- Modify: `lucidx-deploy/apisix-cluster/02-etcd.yaml`
- Modify: `lucidx-deploy/apisix-cluster/dashboard-secret.yaml`
- Modify: `lucidx-deploy/docker-compose.saas.yaml`
- Modify: `lucidx-deploy/nacos/config/application-common.yaml`
- Modify: `lucidx-deploy/nacos/config/shared-db.yaml`

**Interfaces:**

- Produces: `check(root: Path) -> list[str]`
- Consumes: PyYAML, `.yamllint.yml`, and the existing Nacos environment-variable catalog test.

- [x] **Step 1: Write failing tests for duplicate keys, merge overrides, multi-document YAML, tabs, line length, and key order**
- [x] **Step 2: Run tests and verify expected failures**
- [x] **Step 3: Implement the YAML validator and yamllint configuration**
- [x] **Step 4: Apply mechanical YAML fixes**
- [x] **Step 5: Run tests, yamllint, and baseline checks**
- [x] **Step 6: Wire YAML checks into CI**

### Task 4: Python, PowerShell, and Markdown gates

**Files:**

- Create: `pyproject.toml`
- Create: `.markdownlint.jsonc`
- Create: `.github/scripts/README.md`
- Create: `lucidx-deploy/scripts/README.md`
- Create: `.github/scripts/check_docs_governance.py`
- Create: `.github/scripts/test_check_docs_governance.py`
- Create: `.github/scripts/resolve_change_base.py`
- Create: `.github/scripts/test_resolve_change_base.py`
- Modify: `.github/requirements.txt`
- Modify: `.github/workflows/ci.yml`
- Modify: `AGENTS.PROJECT.md`

**Interfaces:**

- Produces: pinned Ruff/yamllint versions, Ruff configuration, Markdown rules, and CI commands.
- Consumes: existing Python script tests and GitHub Actions baseline SHA convention.

- [x] **Step 1: Add failing project-tool tests for pinned versions and CI wiring**
- [x] **Step 2: Run tests and verify expected failures**
- [x] **Step 3: Add Ruff, Markdown, and PowerShell configuration and requirements**
- [x] **Step 4: Wire checks into CI and document local commands**
- [x] **Step 5: Run Ruff and script tests; run PSScriptAnalyzer when pwsh is available**

### Task 5: Full validation and review

**Files:**

- Modify: only files required to fix review findings

**Interfaces:**

- Consumes: all gates and checks introduced by Tasks 1–4.

- [x] **Step 1: Run all local acceptance commands**
- [x] **Step 2: Run existing quality, baseline, build-policy, generated-artifact, and script tests**
- [x] **Step 3: Run `git diff --check` and inspect the final diff**
- [x] **Step 4: Perform independent review and fix Critical/Important findings**
- [x] **Step 5: Report exact results and environment limitations**

## Review Outcome

- Independent review reported 1 Critical、7 Important、7 Minor。
- Critical 与 Important 已全部修复，并补充回归测试。
- Deferred minor：npm、PowerShell Gallery 与 Python 传递依赖尚未完成全量 lock/hash 固化；当前已固定直接工具版本，npm 禁用生命周期脚本。

## Completion Criteria

- All new unit tests pass.
- POM and YAML validators are wired into CI.
- Ruff and yamllint pass locally.
- Existing Checkstyle, PMD, baseline, build-policy, generated-artifact, and script tests pass.
- No business source code, migration, API contract, or golden file changes are included.
- Any check that cannot run locally is reported explicitly.
