# LucidX Documentation and Script Consolidation Implementation Plan

**Status:** Complete
**Owner:** LucidX 项目维护者
**Created:** 2026-12-28
**Updated:** 2026-12-28

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make documentation navigable and scripts discoverable without deleting history or changing business behavior.

**Architecture:** Add a documentation index, move completed plans/specs into a documented archive, introduce a canonical Python CLI for existing cross-platform tools, and enforce script inventory documentation in CI.

**Tech Stack:** Markdown, Python 3.13, PowerShell 5.1/7, existing GitHub Actions quality jobs.

**Spec:** [工程规范化整改基线](../../standards/remediation-baseline.md)

## Global Constraints

- Do not delete historical plans, specs, scripts, or evidence.
- Do not change business source code or deployment behavior.
- Do not commit, branch, push, merge, or rewrite Git history.
- PowerShell remains a thin Windows wrapper; Python remains the cross-platform implementation.

## Review Focus

- Archived document links must still resolve.
- The canonical CLI must preserve existing script arguments and exit codes.
- Script inventory checks must ignore generated/cache directories.
- PowerShell wrappers must remain ASCII-only and fail on nonzero Python exit codes.

---

### Task 1: Inventory

**Files:**

- Create: `docs/superpowers/plans/2026-12-28-lucidx-docs-script-consolidation.md`

**Interfaces:**

- Produces: the archive and script-entry scope.

- [x] **Step 1: Inventory plans, specs, references and script directories**
- [x] **Step 2: Identify completed documents and duplicate entry points**

### Task 2: Documentation navigation and archive

**Files:**

- Create: `docs/README.md`
- Create: `docs/archive/README.md`
- Move: `docs/superpowers/plans/*.md` to `docs/archive/plans/`
- Move: `docs/superpowers/specs/*.md` to `docs/archive/specs/`
- Move: `docs/plans/*.md` to `docs/archive/plans/`
- Modify: `README.md`

**Interfaces:**

- Produces: a navigable docs tree and resolved archive links.

- [x] **Step 1: Create docs and archive indexes**
- [x] **Step 2: Move completed plans/specs without deleting content**
- [x] **Step 3: Update references and run link governance**

### Task 3: Canonical script entry and inventory gate

**Files:**

- Create: `lucidx-deploy/scripts/lucidx.py`
- Create: `lucidx-deploy/scripts/build_images.py`
- Create: `.github/scripts/check_script_inventory.py`
- Create: `.github/scripts/test_check_script_inventory.py`
- Create: `.github/scripts/test_lucidx_cli.py`
- Create: `.github/scripts/test_build_images.py`
- Modify: `lucidx-deploy/scripts/Deploy-LxCloud.ps1`
- Modify: `lucidx-deploy/scripts/Build-LxImages.ps1`
- Modify: `lucidx-deploy/scripts/README.md`
- Modify: `.github/workflows/ci.yml`
- Modify: `.github/scripts/test_project_tools.py`
- Modify: `.github/scripts/README.md`
- Modify: `AGENTS.PROJECT.md`

**Interfaces:**

- Produces: `lucidx.py` dispatcher and `check_script_inventory.check(root)`.

- [x] **Step 1: Write failing CLI and inventory tests**
- [x] **Step 2: Implement canonical dispatcher**
- [x] **Step 3: Point PowerShell wrappers at the dispatcher**
- [x] **Step 4: Add inventory gate and documentation**
- [x] **Step 5: Run focused tests and PowerShell analysis**

### Task 4: Validation and review

**Files:**

- Modify: only files required to fix review findings

**Interfaces:**

- Consumes: all changes from Tasks 1–3.

- [x] **Step 1: Run docs, script, static and regression checks**
- [x] **Step 2: Perform independent review and fix Critical/Important findings**
- [x] **Step 3: Report exact results and remaining risks**

## Review Outcome

- Independent review reported no Critical findings, 6 Important findings and 3 Minor findings.
- Fixed archived ADR links and added complete Markdown link-graph validation.
- Added missing canonical CLI commands and moved image build orchestration into Python.
- Hardened script inventory with exact recursive matching and stale-entry detection.
- Fixed manual-run baseline resolution and fail-closed native command handling.
- Aligned active-plan metadata, directory-link handling and baseline newline/archive policy.
- Full Python suite still has 3 environment errors because `pwsh` is unavailable; modified PowerShell wrappers passed PSScriptAnalyzer separately.
