# LucidX Java Comment Hygiene Implementation Plan

**Status:** Complete
**Owner:** LucidX 项目维护者
**Created:** 2026-12-28
**Updated:** 2026-12-28

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a deterministic Java comment hygiene gate and remove existing historical phase references without changing business behavior.

**Architecture:** Scan Java comments with a small state machine that ignores strings and text blocks, reject historical/AI markers and untracked TODO/FIXME comments, then clean the four current violations and wire the check into CI.

**Tech Stack:** Python 3.13, existing GitHub Actions quality job, Checkstyle/PMD.

**Spec:** [工程规范化整改基线](../../standards/remediation-baseline.md)

## Global Constraints

- Do not change Java behavior, signatures, annotations, imports, or formatting beyond comment text.
- Do not bulk-generate Javadoc.
- Do not commit, branch, push, merge, or rewrite Git history.
- The gate must inspect comments only, not string literals or text blocks.

## Review Focus

- Comment-like text inside strings must not be reported.
- TODO/FIXME with a ticket identifier must remain allowed.
- Multi-line comments must report the correct starting line.
- The four existing historical references must be rewritten as durable domain explanations.

---

### Task 1: Inventory and plan

**Files:**

- Create: `docs/superpowers/plans/2026-12-28-lucidx-java-comment-hygiene.md`

**Interfaces:**

- Produces: the exact four-file cleanup scope.

- [x] **Step 1: Scan Java sources for historical/AI/TODO markers**
- [x] **Step 2: Inspect the four matching comments**

### Task 2: Add comment hygiene gate

**Files:**

- Create: `.github/scripts/check_java_comments.py`
- Create: `.github/scripts/test_check_java_comments.py`
- Modify: `.github/workflows/ci.yml`
- Modify: `.github/scripts/test_project_tools.py`
- Modify: `.github/scripts/README.md`
- Modify: `AGENTS.PROJECT.md`

**Interfaces:**

- Produces: `check(root: Path) -> list[str]`

- [x] **Step 1: Write failing tests for markers, tickets, strings and text blocks**
- [x] **Step 2: Implement the comment extractor and validator**
- [x] **Step 3: Wire the validator into CI and documentation**
- [x] **Step 4: Run focused tests**

### Task 3: Clean existing comments

**Files:**

- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/mapper/TenantMapper.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/domain/model/entity/Tenant.java`
- Modify: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/TenantServiceIntegrationTest.java`
- Modify: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/RoleServiceIntegrationTest.java`
- Modify: `docs/standards/remediation-baseline.md`

**Interfaces:**

- Produces: a clean full-repository Java comment gate.

- [x] **Step 1: Replace historical references with durable domain explanations**
- [x] **Step 2: Run the full Java comment gate**

### Task 4: Validation and review

**Files:**

- Modify: only files required to fix review findings

**Interfaces:**

- Consumes: all changes from Tasks 1–3.

- [x] **Step 1: Run comment gate, Checkstyle/PMD, script tests and diff checks**
- [x] **Step 2: Perform independent review and fix Critical/Important findings**
- [x] **Step 3: Report exact results and remaining risks**

## Review Outcome

- Independent review reported no Critical findings, 5 Important findings and 4 Minor findings.
- Fixed text-block escape parity, Unicode delimiter handling, CJK-adjacent marker detection and per-marker TODO ticket validation.
- Narrowed historical/AI rules to documented semantics and removed stale fixture counts from the role test comment.
- Added missing-root failure handling and exact CI command assertions.
- Full Python suite still has 3 environment errors because `pwsh` is unavailable; PowerShell static analysis passed separately.
