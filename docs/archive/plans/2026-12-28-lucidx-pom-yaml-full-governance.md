# LucidX POM/YAML Full Governance Implementation Plan

**Status:** Complete
**Owner:** LucidX 项目维护者
**Created:** 2026-12-28
**Updated:** 2026-12-28

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove remaining repository-wide POM ordering debt and ensure generated POM/YAML templates satisfy the governance gates.

**Architecture:** Keep the existing parent/BOM structure. Apply mechanical dependency reordering only, update the standalone service POM template, and extend generation checks so rendered POM/YAML files are validated by the same gates.

**Tech Stack:** Maven, FreeMarker, Python, PyYAML, existing POM/YAML validators.

**Spec:** [工程规范化整改基线](../../standards/remediation-baseline.md)

## Global Constraints

- Do not change business source code, dependency versions, exclusions, scopes, or plugin behavior.
- Do not commit, branch, push, merge, or rewrite Git history.
- Generated files remain template-owned; update templates and golden evidence together.
- All repository POM files must pass `check_pom_style.py` without a base filter after this phase.

## Review Focus

- Dependency reordering must preserve Maven resolution and mediation.
- Generated standalone POMs must pass the same scope-order policy as handwritten modules.
- YAML templates must remain parseable and keep canonical top-level key order.
- Golden updates must be limited to outputs actually changed by template updates.

---

### Task 1: Inventory remaining debt

**Files:**

- Modify: `docs/superpowers/plans/2026-12-28-lucidx-pom-yaml-full-governance.md`

**Interfaces:**

- Produces: the exact POM and template change list.

- [x] **Step 1: Run full POM/YAML gates and inspect affected modules**
- [x] **Step 2: Inspect service and contract POM templates plus YAML template**

### Task 2: Reorder repository POM dependencies

**Files:**

- Modify: `lucidx-extensions/lucidx-extension-support/pom.xml`
- Modify: `lucidx-extensions/lucidx-integration/pom.xml`
- Modify: `lucidx-services/lucidx-auth/pom.xml`
- Modify: `lucidx-services/lucidx-bff/pom.xml`
- Modify: `lucidx-services/lucidx-gateway/pom.xml`
- Modify: `lucidx-starters/lucidx-audit-spring-boot-starter/pom.xml`
- Modify: `lucidx-starters/lucidx-logging-spring-boot-starter/pom.xml`
- Modify: `lucidx-starters/lucidx-notify-spring-boot-starter/pom.xml`
- Modify: `lucidx-starters/lucidx-resilience-spring-boot-starter/pom.xml`

**Interfaces:**

- Produces: a clean full-repository POM gate result.

- [x] **Step 1: Move compile/runtime/provided dependencies before test dependencies without changing coordinates**
- [x] **Step 2: Run full POM gate**
- [x] **Step 3: Compile affected reactors**

### Task 3: Align generation templates and checks

**Files:**

- Modify: `lucidx-tooling/lucidx-codegen/src/main/resources/templates/service-pom.xml.ftl.txt`
- Modify: `.github/scripts/check_generated_artifacts.py`
- Modify: `.github/scripts/test_codegen.py`

**Interfaces:**

- Produces: generated POM/YAML validation inside the existing drift gate.

- [x] **Step 1: Add a failing test requiring generated POM/YAML style validation**
- [x] **Step 2: Fix the service POM template scope order**
- [x] **Step 3: Validate generated POM/YAML with existing governance checkers**
- [x] **Step 4: Run codegen tests and drift checks**

### Task 4: Full validation and review

**Files:**

- Modify: only files required to fix review findings

**Interfaces:**

- Consumes: all changes from Tasks 1–3.

- [x] **Step 1: Run full POM/YAML gates, quality checks, codegen tests and focused Maven builds**
- [x] **Step 2: Inspect final diff and run `git diff --check`**
- [x] **Step 3: Perform independent review and fix Critical/Important findings**
- [x] **Step 4: Report exact results and remaining risks**

## Review Outcome

- Independent review reported no Critical findings, 2 Important findings and 2 Minor findings.
- Added pinned Python requirements to the codegen CI job.
- Added generated-path containment checks and traversal regression tests.
- Derived standalone governed paths from the business domain and added POM/YAML positive and negative tests.
- Full Python suite still has 3 environment errors because `pwsh` is unavailable; PowerShell static analysis passed separately.
