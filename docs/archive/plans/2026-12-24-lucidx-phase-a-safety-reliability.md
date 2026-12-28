# LucidX Phase A Safety and Reliability Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Establish platform-level safety and reliability contracts for user session revocation, file I/O transaction boundaries, tenant inserts, and menu resource governance.

**Architecture:** Add a forward-only V16 migration and user-level token version while retaining tenant-level revocation for broad changes. Move object storage I/O outside database transactions. Harden the ORM tenant insert path and add resource revision/route validation with matching frontend conflict handling.

**Tech Stack:** Java 21, Spring Boot 4.1.3, Spring Security, MyBatis-Plus, PostgreSQL 16, Flyway, JUnit 5, AssertJ, Mockito, Testcontainers, Vue 3, TypeScript, Vitest, Playwright.

**Spec:** [LucidX SaaS 平台成熟化设计](../specs/2026-12-24-lucidx-saas-maturity-design.md)

## Global Constraints

- Java 21、Spring Boot 4.1.3、Spring Framework 7、Jakarta EE 11、Servlet 6.1。
- PostgreSQL 16 + ROW remains the only declared supported isolation mode.
- Flyway migrations are append-only; do not modify V1～V15.
- Service-to-service dependencies remain limited to `lucidx-api-*`.
- Browser authentication remains BFF HttpOnly Cookie + CSRF.
- Production code uses tabs, LF, no wildcard imports, no `var`, no `System.out`.
- New behavior requires failing tests first and regression coverage.
- No commits, branches, pushes, or Git configuration changes unless explicitly requested.

## Review Focus

- Old JWTs without `uv` must be accepted as version 0 but rejected after the user version advances.
- User-level revocation must invalidate data/field policy snapshots without invalidating unrelated users in the tenant.
- Explicit `tenant_id` inserts with a foreign value must fail before SQL execution.
- Resource route uniqueness must normalize case and trailing slashes and reject historical duplicates clearly.
- Object storage calls must execute with no active database transaction, including failure paths.

---

### Task 1: Add V16 migration for user session version and resource revision

**Files:**

- Create: `lucidx-deploy/sql/migration/V16__user_session_resource_revision.sql`
- Test: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/migration/UserSessionResourceMigrationTest.java`

**Interfaces:**

- Produces: `lx_sys_user.user_session_version BIGINT NOT NULL DEFAULT 0`
- Produces: `lx_sys_resource.revision BIGINT NOT NULL DEFAULT 0`
- Produces: tenant `policy_revision` refresh on `lx_sys_user` insert/update/delete
- Produces: unique active visible MENU route index using `lower(rtrim(route_path, '/'))`

- [ ] **Step 1: Write the failing migration test**
  - Assert both columns exist with defaults.
  - Assert a user update refreshes only its tenant `policy_revision`.
  - Assert duplicate active visible menu routes fail while hidden or disabled duplicates remain allowed.

- [ ] **Step 2: Run the test and verify migration is missing**
  - Run: `.\mvnw.cmd -B -ntp -pl lucidx-services/lucidx-system -am -Dtest=UserSessionResourceMigrationTest -Dsurefire.failIfNoSpecifiedTests=false test`
  - Expected: FAIL because V16 columns/index/trigger do not exist.

- [ ] **Step 3: Implement V16**
  - Add columns, user policy trigger, duplicate-route preflight with a clear exception, and partial unique index.
  - Do not modify earlier migrations.

- [ ] **Step 4: Run the migration test**
  - Expected: PASS.

### Task 2: Implement user-level JWT revocation

**Files:**

- Modify: `lucidx-common/lucidx-core/src/main/java/com/lucidx/common/core/constant/LxConstants.java`
- Modify: `lucidx-api/lucidx-api-system/src/main/java/com/lucidx/api/system/dto/PermissionSnapshotDTO.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/domain/model/entity/User.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/dataobject/UserDO.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/gateway/impl/UserConverter.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/domain/gateway/UserGateway.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/gateway/impl/UserGatewayImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/UserQueryService.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/impl/UserQueryServiceImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/support/PolicySubjects.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/impl/PermissionQueryServiceImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/impl/UserCommandServiceImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/impl/UserMembershipServiceImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/adapter/security/SystemSessionGuard.java`
- Modify: `lucidx-services/lucidx-auth/src/main/java/com/lucidx/auth/config/LxCredentialAuthenticator.java`
- Test: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/UserSessionVersionIntegrationTest.java`
- Test: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/adapter/security/SystemSessionGuardTest.java`
- Test: `lucidx-services/lucidx-auth/src/test/java/com/lucidx/auth/config/LxCredentialAuthenticatorClaimsTest.java`

**Interfaces:**

- Produces: `LxConstants.CLAIM_USER_TSV = "uv"`
- Produces: `PermissionSnapshotDTO(..., Long sessionVersion, Long userSessionVersion)` plus compatible six-argument constructor
- Produces: `UserGateway.long userSessionVersion(long userId)`
- Produces: `UserGateway.void bumpUserSessionVersion(long userId)`
- Produces: `UserQueryService.long userSessionVersion(long userId)`
- Produces: `User.long sessionVersion()`
- Consumes: V16 `user_session_version` and user policy trigger

- [ ] **Step 1: Write failing tests**
  - Reset password increments only the target user's version and leaves tenant `session_version` unchanged.
  - Status change and role/membership replacement invalidate only the target user's JWT.
  - Missing `uv` is treated as 0; mismatched positive `uv` is rejected.
  - Auth access token contains `uv` from the permission snapshot.
  - Data/field policy cache is invalidated by `policy_revision` after user relation changes.

- [ ] **Step 2: Run targeted tests and verify failure**
  - Run the three named test classes.
  - Expected: FAIL because `uv`, column mapping, and user version methods do not exist.

- [ ] **Step 3: Implement backend and claim changes**
  - Add the user version field through domain, persistence, snapshot, and guard.
  - Replace tenant-wide bumps for single-user operations with `bumpUserSessionVersion`.
  - Keep tenant-wide bumps for role/resource/package changes.
  - Add `uv` to auth claims with missing-value compatibility.

- [ ] **Step 4: Run targeted tests**
  - Expected: PASS.

- [ ] **Step 5: Run Auth/API/System regression**
  - Run: `.\mvnw.cmd -B -ntp -pl lucidx-services/lucidx-auth,lucidx-services/lucidx-system -am test`
  - Expected: PASS with no skipped required tests.

### Task 3: Reject foreign explicit tenant inserts

**Files:**

- Create: `lucidx-starters/lucidx-orm-spring-boot-starter/src/main/java/com/lucidx/common/orm/tenant/TenantInsertGuard.java`
- Modify: `lucidx-starters/lucidx-orm-spring-boot-starter/src/main/java/com/lucidx/common/orm/tenant/LxTenantLineInterceptor.java`
- Test: `lucidx-starters/lucidx-orm-spring-boot-starter/src/test/java/com/lucidx/common/orm/tenant/TenantInsertGuardTest.java`
- Test: `lucidx-starters/lucidx-orm-spring-boot-starter/src/test/java/com/lucidx/common/orm/it/DemoOrderTenantIsolationTest.java`

**Interfaces:**

- Produces: `TenantInsertGuard.validate(Insert insert, long tenantId)`
- Consumes: `TenantContextHolder.require().tenantId()`
- Produces: `ServiceException` with `CROSS_TENANT_DENIED` for mismatched literal tenant values

- [ ] **Step 1: Write failing tests**
  - Explicit current tenant literal succeeds.
  - Explicit foreign tenant literal fails.
  - Parameterized tenant value is resolved from MyBatis additional parameters when available; unresolved values fail closed.
  - Inserts without `tenant_id` continue to receive the interceptor-provided value.

- [ ] **Step 2: Run tests and verify failure**
  - Run: `.\mvnw.cmd -B -ntp -pl lucidx-starters/lucidx-orm-spring-boot-starter -am -Dtest=TenantInsertGuardTest,DemoOrderTenantIsolationTest -Dsurefire.failIfNoSpecifiedTests=false test`
  - Expected: FAIL because explicit foreign values are currently trusted.

- [ ] **Step 3: Implement guard in `processInsert`**
  - Validate before delegating to `super.processInsert`.
  - Preserve relation/global table behavior and platform read-only semantics.

- [ ] **Step 4: Run targeted ORM tests**
  - Expected: PASS.

### Task 4: Add menu resource validation and optimistic revision

**Files:**

- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/support/ResourceRules.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/domain/model/entity/Resource.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/dataobject/ResourceDO.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/gateway/impl/ResourceConverter.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/domain/gateway/ResourceGateway.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/gateway/impl/ResourceGatewayImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/ResourceCommandService.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/impl/ResourceCommandServiceImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/dto/ResourceUpdateCmd.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/adapter/web/ResourceController.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/vo/ResourceVO.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/assembler/ResourceAssembler.java`
- Modify: `lucidx-fe/src/types/system.ts`
- Modify: `lucidx-fe/src/api/menu.ts`
- Modify: `lucidx-fe/src/views/system/menu/menuForm.ts`
- Modify: `lucidx-fe/src/views/system/menu/components/MenuFormDialog.vue`
- Modify: `lucidx-fe/src/views/system/menu/index.vue`
- Create: `.github/scripts/check_frontend_components.py`
- Test: `.github/scripts/test_check_frontend_components.py`
- Test: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/ResourceGovernanceIntegrationTest.java`
- Test: `lucidx-fe/src/views/system/menu/menuForm.test.ts`

**Interfaces:**

- Produces: `ResourceRules.validatePageTarget(Resource resource)`
- Produces: `ResourceRules.normalizeRoute(String routePath)`
- Produces: `Resource.long revision()`
- Produces: `ResourceGateway.update(Resource resource, long expectedRevision)`
- Produces: `ResourceGateway.deleteById(long resourceId, long expectedRevision)`
- Consumes: V16 `revision` and unique route index

- [ ] **Step 1: Write failing backend tests**
  - Visible active MENU without route or component is rejected.
  - Component path outside `[a-z0-9][a-z0-9/_/-]*` is rejected.
  - Case/trailing-slash route duplicate is rejected.
  - Stale `expectedRevision` update/delete returns conflict.
  - Delete rechecks children and references while holding the resource row lock.

- [ ] **Step 2: Write failing frontend tests**
  - Edit payload includes `expectedRevision`.
  - Delete request includes `expectedRevision`.
  - Missing revision disables editing with an upgrade message.

- [ ] **Step 3: Write failing component-manifest check**
  - Seed component paths that do not exist fail the script.
  - Current seed and generated asset paths pass.

- [ ] **Step 4: Run tests and verify failure**
  - Run backend, frontend, and Python targeted tests.
  - Expected: FAIL because revision and server validation do not exist.

- [ ] **Step 5: Implement backend governance**
  - Add revision mapping, row locking, version checks, route/component validation, and conflict errors.
  - Return revision in resource tree/navigation VOs.

- [ ] **Step 6: Implement frontend revision flow**
  - Send `expectedRevision` on update/delete.
  - Show conflict/upgrade guidance and reload instead of overwriting.

- [ ] **Step 7: Implement component manifest check**
  - Parse resource seeds and verify component files exist.
  - Add the script to the baseline quality command.

- [ ] **Step 8: Run targeted tests**
  - Expected: PASS.

### Task 5: Move file object I/O outside database transactions

**Files:**

- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/FileUploadTransactionService.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/FileDownloadTransactionService.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/FileService.java`
- Test: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/FileTransactionBoundaryIntegrationTest.java`
- Test: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/FileAndInboxIntegrationTest.java`

**Interfaces:**

- Produces: `FileUploadTransactionService.recordUpload(FileUpload upload, ObjectKey key, long actor)`
- Produces: `FileDownloadTransactionService.metadata(long id)`
- Produces: `FileDownloadTransactionService.completeDownload(long id)`
- Consumes: existing `FileCleanupGateway`, `FileGateway`, `ObjectStore`, `SaasAccess`

- [ ] **Step 1: Write failing transaction-boundary tests**
  - Mock `ObjectStore.put` and assert `TransactionSynchronizationManager.isActualTransactionActive()` is false.
  - Mock `ObjectStore.open` and assert no transaction is active.
  - Metadata failure after object write leaves one cleanup intent and no file metadata.
  - Audit failure rolls back metadata and preserves cleanup intent.
  - Existing cross-tenant and integrity tests continue to pass.

- [ ] **Step 2: Run tests and verify failure**
  - Run: `.\mvnw.cmd -B -ntp -pl lucidx-services/lucidx-system -am -Dtest=FileTransactionBoundaryIntegrationTest,FileAndInboxIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test`
  - Expected: FAIL because storage calls currently run inside `FileService` transactions.

- [ ] **Step 3: Implement split services**
  - `FileService.upload` becomes non-transactional orchestration.
  - `FileUploadTransactionService.recordUpload` confirms cleanup intent, inserts metadata, and is `@Audited`.
  - `FileService.download` reads metadata in a short read-only transaction, reads object storage outside a transaction, then calls `completeDownload` for audited completion.
  - Preserve all authorization, integrity, and cleanup behavior.

- [ ] **Step 4: Run file tests**
  - Expected: PASS.

### Task 6: Phase A regression and documentation

**Files:**

- Modify: `docs/implementation/security.md`
- Modify: `docs/implementation/user-management.md`
- Modify: `docs/implementation/apikey-management.md` only if API Key claim behavior changes
- Modify: `lucidx-deploy/sql/README.md`
- Modify: `AGENTS.PROJECT.md` if a new quality command is added

- [ ] **Step 1: Run backend unit and targeted integration tests**
  - `.\mvnw.cmd -B -ntp -Punit-tests test`
  - `.\mvnw.cmd -B -ntp -pl lucidx-services/lucidx-system,lucidx-services/lucidx-auth,lucidx-starters/lucidx-orm-spring-boot-starter -am verify "-Dlucidx.testcontainers=true"`

- [ ] **Step 2: Run frontend gates**
  - `npm.cmd --prefix lucidx-fe run type-check`
  - `npm.cmd --prefix lucidx-fe run lint`
  - `npm.cmd --prefix lucidx-fe run test:unit`
  - `npm.cmd --prefix lucidx-fe run format:check`
  - `npm.cmd --prefix lucidx-fe run build`
  - `npm.cmd --prefix lucidx-fe run test:e2e:fixtures`

- [ ] **Step 3: Run static and policy checks**
  - `.\mvnw.cmd -B -ntp -f .github/quality/pom.xml validate`
  - `python .github/scripts/check_secrets.py`
  - `python .github/scripts/check_baseline.py`
  - `python -m unittest discover -s .github/scripts -p "test_*.py"`
  - `git diff --check`

- [ ] **Step 4: Update upgrade/rollback documentation**
  - Document V16, `uv` compatibility, resource revision behavior, file transaction changes, and rollback constraints.

- [ ] **Step 5: Independent review**
  - Dispatch a read-only reviewer to inspect the complete Phase A diff against the spec and report correctness, regression, security, and missing-test findings.
