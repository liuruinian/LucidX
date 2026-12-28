# LucidX Codegen Readability Alignment Implementation Plan

**Status:** Completed
**Owner:** LucidX 项目维护者
**Created:** 2026-12-28
**Updated:** 2026-12-28

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bring generated public APIs and complex-rule comments in line with the dictionary readability pilot without changing generated behavior.

**Architecture:** Add concise Chinese Javadoc to FreeMarker templates for web, application, domain, contract and persistence types; regenerate the asset example; review and update golden hashes; verify generated and standalone builds.

**Tech Stack:** Java 21, FreeMarker, Maven, Python unittest, existing codegen drift gate.

**Spec:** [字典域可读性样板](2026-12-28-lucidx-dict-readability-pilot.md)

## Global Constraints

- Change template comments only in this phase; do not alter generated signatures, annotations, SQL, validation or control flow. The standalone POM dependency reorder belongs to the preceding POM governance phase and remains covered by generated-POM validation.
- Keep generated lines within the 120-character Java limit.
- Update golden only after reviewing the generated diff.
- Do not commit, branch, push, merge or rewrite Git history.

## Review Focus

- Generated Javadoc must accurately describe permissions, tenant boundaries, field projection and failure behavior.
- Template comments must not duplicate implementation details or introduce false claims.
- Golden updates must be limited to files changed by template documentation.
- Generated and standalone builds must remain green.

---

### Task 1: Inventory

**Files:**

- Create: `docs/superpowers/plans/2026-12-28-lucidx-codegen-readability.md`

**Interfaces:**

- Produces: the template cleanup scope.

- [x] **Step 1: Compare public API templates with the dictionary pilot**
- [x] **Step 2: Identify templates requiring class, method or invariant Javadoc**

### Task 2: Template documentation

**Files:**

- Modify: `lucidx-tooling/lucidx-codegen/src/main/resources/templates/*.ftl.txt`

**Interfaces:**

- Produces: documented generated public contracts.

- [x] **Step 1: Add web and application service Javadoc**
- [x] **Step 2: Add domain, contract and persistence Javadoc**
- [x] **Step 3: Run template rendering and Checkstyle checks**

### Task 3: Generated artifacts and golden

**Files:**

- Modify: generated asset files under `lucidx-services/lucidx-system` and `lucidx-fe`
- Modify: `docs/codegen/golden/asset.sha256.json`

**Interfaces:**

- Produces: regenerated example and updated golden evidence.

- [x] **Step 1: Generate the asset example and review the diff**
- [x] **Step 2: Update golden hashes**
- [x] **Step 3: Run drift, idempotency and standalone generation checks**

### Task 4: Validation and review

**Files:**

- Modify: only files required to fix review findings

**Interfaces:**

- Consumes: all template and generated changes.

- [x] **Step 1: Run codegen tests, compilation, static checks and script tests**
- [x] **Step 2: Perform independent review and fix Critical/Important findings**
- [x] **Step 3: Report exact results and remaining risks**

## Review Outcome

- 独立评审未发现剩余 Critical 或 Important 问题；Minor 项已修复并复验。
- 20 个 FreeMarker 模板已补齐统一中文 Javadoc；13 个 A 类 Asset Java 文件重新生成，B/C 类 golden 哈希保持不变。
- `check_generated_artifacts.py --require-installed --standalone` 退出码 0，21 个模块全部 `BUILD SUCCESS`，包含真实 PostgreSQL 16 与 Redis 7.4 集成测试。
- `AssetTest` 与 `AssetAuthorizationTest` 共 2 项通过；代码生成 12 项、字典样板 2 项通过；PMD 与 Checkstyle 通过，0 个 Checkstyle 违规。
- Ruff、yamllint、Markdownlint、POM/YAML、文档治理、脚本清单、Java 注释、秘密与基线检查均通过。
- 全量 Python 脚本测试运行 261 项，258 项通过；3 项因本机缺少 `pwsh` 报环境错误，未修改测试或门禁。
