# LucidX Dictionary Readability Pilot Implementation Plan

**Status:** Complete
**Owner:** LucidX 项目维护者
**Created:** 2026-12-28
**Updated:** 2026-12-28

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Establish a reusable Java readability and Javadoc pattern in the System dictionary vertical slice without changing behavior.

**Architecture:** Document public web, application, domain and persistence contracts; explain non-obvious revision, locking and deletion rules; add a small source-level regression test for the pilot's required documentation anchors.

**Tech Stack:** Java 21, Spring Boot 4.1.3, JUnit 5, Python unittest, existing Checkstyle/PMD gates.

**Spec:** [公司 Java 编程规范](../../../JAVA_CODING_GUIDELINES.md)

## Global Constraints

- Change comments and Javadoc only; do not alter signatures, annotations, control flow, SQL or validation rules.
- Do not document trivial getters or repeat implementation details.
- Use Chinese, imperative first sentences, `{@code ...}` for code identifiers and `<p>` for paragraphs.
- Do not commit, branch, push, merge or rewrite Git history.

## Review Focus

- Public contracts must state intent, constraints and failure behavior without restating code.
- Domain Javadoc must explain stable identity, revision and deletion invariants.
- Persistence Javadoc must explain row locking and global-table behavior.
- The readability regression test must fail if required documentation anchors are removed.

---

### Task 1: Inventory

**Files:**

- Create: `docs/superpowers/plans/2026-12-28-lucidx-dict-readability-pilot.md`

**Interfaces:**

- Produces: the pilot file and documentation scope.

- [x] **Step 1: Inspect dictionary Controller, services, domain, DTOs, gateway and mapper**
- [x] **Step 2: Identify public contracts and non-obvious rules**

### Task 2: Documentation cleanup

**Files:**

- Modify: dictionary slice Java files under `lucidx-services/lucidx-system/src/main/java`

**Interfaces:**

- Produces: documented public contracts and durable domain explanations.

- [x] **Step 1: Add Controller and application service contract Javadoc**
- [x] **Step 2: Add domain invariant and persistence locking Javadoc**
- [x] **Step 3: Remove or simplify redundant comments**

### Task 3: Readability regression check

**Files:**

- Create: `.github/scripts/test_dict_readability.py`
- Modify: `.github/workflows/ci.yml`
- Modify: `.github/scripts/test_project_tools.py`
- Modify: `.github/scripts/README.md`

**Interfaces:**

- Produces: a focused test protecting required pilot documentation anchors.

- [x] **Step 1: Write a failing source-level documentation test**
- [x] **Step 2: Run it and verify expected failures**
- [x] **Step 3: Wire the test into script discovery and CI**

### Task 4: Validation and review

**Files:**

- Modify: only files required to fix review findings

**Interfaces:**

- Consumes: all pilot changes.

- [x] **Step 1: Run focused tests, Checkstyle/PMD, compilation and diff checks**
- [x] **Step 2: Perform independent review and fix Critical/Important findings**
- [x] **Step 3: Report exact results and remaining risks**

## Review Outcome

- Independent review reported no Critical findings, 4 Important findings and 3 Minor findings.
- Replaced whole-file substring checks with Javadoc blocks attached to specific declarations.
- Documented the `FOR UPDATE` / `FOR SHARE` handshake and why revisionless deletes still require the exclusive lock.
- Corrected revision documentation to describe an opaque token, null-versus-blank behavior and physical deletion/code reuse.
- Removed redundant `active()` Javadoc, clarified global-data reads and strengthened unconditional CI assertions.
- Full Python suite still has 3 environment errors because `pwsh` is unavailable; dictionary tests and static checks passed separately.
