# LucidX Python Ruff Full Governance Implementation Plan

**Status:** Complete
**Owner:** LucidX 项目维护者
**Created:** 2026-12-28
**Updated:** 2026-12-28

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove all repository Python Ruff lint and formatting debt and enforce Ruff across the full repository in CI.

**Architecture:** Apply Ruff safe fixes and formatting by directory, manually resolve intentional dynamic-import E402 cases and the stale Nacos test fixture, then replace change-scoped Ruff CI with full-repository checks.

**Tech Stack:** Python 3.13, Ruff 0.17.8, existing unittest suite and GitHub Actions.

**Spec:** [工程规范化整改基线](../../standards/remediation-baseline.md)

## Global Constraints

- Do not change script behavior, command-line contracts, environment handling, or security checks.
- Do not modify generated files or business source code.
- Do not commit, branch, push, merge, or rewrite Git history.
- Dynamic imports required after `sys.path` setup must use explicit `# noqa: E402` with the reason preserved.

## Review Focus

- Ruff formatting must not alter SQL, shell, JSON, or other string literals.
- The Nacos test fix must load a fresh fixture for each mutation case.
- Dynamic-import suppressions must be limited to imports that intentionally follow path setup.
- Full-repository Ruff must pass in CI without excluding source directories.

---

### Task 1: Inventory

**Files:**

- Create: `docs/superpowers/plans/2026-12-28-lucidx-python-ruff-governance.md`

**Interfaces:**

- Produces: the directory-by-directory cleanup plan.

- [x] **Step 1: Collect lint and format debt**
- [x] **Step 2: Inspect non-auto-fixable findings**

### Task 2: CI scripts

**Files:**

- Modify: `.github/scripts/*.py`

**Interfaces:**

- Produces: a clean `.github/scripts` Ruff result.

- [x] **Step 1: Apply safe Ruff fixes and formatting**
- [x] **Step 2: Fix the Nacos fixture bug and intentional E402 imports**
- [x] **Step 3: Run CI script tests**

### Task 3: Deployment and tooling scripts

**Files:**

- Modify: `lucidx-deploy/**/*.py`

**Interfaces:**

- Produces: a clean `lucidx-deploy` Ruff result.

- [x] **Step 1: Apply safe Ruff fixes and formatting**
- [x] **Step 2: Fix intentional E402 imports**
- [x] **Step 3: Run deployment script tests**

### Task 4: Full gate and review

**Files:**

- Modify: `.github/workflows/ci.yml`
- Modify: `.github/scripts/test_project_tools.py`
- Modify: `docs/standards/remediation-baseline.md`
- Modify: `AGENTS.PROJECT.md`

**Interfaces:**

- Consumes: all Ruff cleanup changes.

- [x] **Step 1: Switch CI to full-repository Ruff check and format check**
- [x] **Step 2: Run full validation and independent review**
- [x] **Step 3: Report exact results and remaining risks**

## Review Outcome

- Independent review reported no Critical findings, 1 Important finding and 3 Minor findings.
- Fixed the PowerShell clean-copy test to preserve the inherited `PATH` and defer the Quickstart import until after Maven/JAR validation.
- Updated documentation to state that Python Ruff is repository-wide.
- Strengthened the CI wiring test to parse unconditional `backend_unit` steps and reject `continue-on-error`.
- Full Python suite still has 3 environment errors because `pwsh` is unavailable; focused Python and PowerShell wrapper checks passed separately.
