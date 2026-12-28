# LucidX Phase D Enterprise Extension and Pilot Readiness Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver Phase D as publishable extension contracts, architecture decision records, feature-flag/test matrices, and a real-pilot acceptance checklist without prematurely implementing MFA, SCIM, billing, or new isolation engines.

**Architecture:** Add framework-free `lucidx-identity-spi` and `lucidx-metering-spi` modules under `lucidx-common`. Extend the existing tenant SPI with descriptor validation and a fail-closed strategy registry, and let the ORM starter select strategies by mode while keeping ROW as the only implemented mode. Document each enterprise capability as an independent, default-off extension with its own ADR and pilot-driven exit criteria.

**Tech Stack:** Java 21, Spring Boot 4.1.3, Spring Framework 7, Jakarta EE 11, PostgreSQL 16, MyBatis-Plus, JUnit 5, AssertJ, Mockito, Testcontainers, Maven Enforcer, ArchUnit.

**Spec:** [LucidX SaaS 平台成熟化设计](../specs/2026-12-24-lucidx-saas-maturity-design.md)

## Global Constraints

- Java 21, Spring Boot 4.1.3, Spring Framework 7, Jakarta EE 11, Servlet 6.1.
- PostgreSQL 16 + ROW remains the only implemented and declared production isolation mode.
- SCHEMA and DATASOURCE are contracts and test matrices only in Phase D; no dynamic schema/router, per-tenant DDL, or new datasource engine is implemented.
- New common SPI modules must remain framework-free and must not depend on starters, services, ORM, Servlet, Redis, or Jackson.
- Service-to-service dependencies remain limited to `lucidx-api-*`.
- Existing OIDC binding, BFF cookie sessions, JWT, API-Key HMAC, audit, notification, and file behavior remain unchanged.
- No Flyway migration is required for Phase D contracts; future implementations must append new migrations.
- Every enterprise capability is default-off and independently releasable; no flag may enable an unimplemented adapter.
- New behavior requires a failing test before implementation.
- Do not mutate Git unless explicitly requested. Phase D remains uncommitted unless the user asks.

## Review Focus

- Identity contracts must be tenant-scoped, immutable, free of credentials in `toString()`, and explicit about which capability is requested.
- Metering contracts must use `BigDecimal`, immutable collections, bounded identifiers, and read-only billing projections; they must not imply payment or subscription implementation.
- The isolation registry must fail closed for unsupported modes, reject duplicate strategy modes, and preserve the existing single ROW default.
- `TenantDescriptor` must reject mismatched mode/location combinations before any schema or datasource switch can occur.
- ADRs and pilot documentation must distinguish delivered contracts from unimplemented adapters and must include feature flags, test matrices, rollback boundaries, and Go/No-Go criteria.

---

### Task 1: Enterprise identity SPI contracts

**Files:**

- Create: `lucidx-common/lucidx-identity-spi/pom.xml`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/IdentityCapability.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/IdentityProtocol.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/IdentityProviderRef.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/IdentitySubjectRef.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/MfaMethod.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/MfaChallenge.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/MfaProof.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/ScimOperation.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/ScimCommand.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/ScimResult.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/IdentityProviderDirectory.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/MfaService.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/ScimProvisioner.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/IdentityBindingChangedEvent.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/MfaStateChangedEvent.java`
- Create: `lucidx-common/lucidx-identity-spi/src/main/java/com/lucidx/common/identity/ScimSyncEvent.java`
- Create: `lucidx-common/lucidx-identity-spi/src/test/java/com/lucidx/common/identity/IdentityContractTest.java`
- Modify: `pom.xml`
- Modify: `lucidx-dependencies/pom.xml`
- Modify: `.github/test-gates.json`

**Interfaces:**

- Produces capability enum `TENANT_IDP`, `MFA`, `SCIM`, `LDAP`, `SAML`.
- Produces protocol enum `OIDC`, `SAML`, `LDAP`.
- Produces immutable tenant-scoped references, MFA challenge/proof, SCIM command/result, and identity events.
- Produces ports `IdentityProviderDirectory`, `MfaService`, `ScimProvisioner`.
- MFA proof `toString()` must redact the proof; no contract may carry passwords, tokens, private keys, or raw assertions.

- [ ] **Step 1: Write failing identity contract tests**
  - Validate positive tenant/user IDs, bounded provider/external identifiers, allowed protocols/capabilities, non-null operation/method/time, and immutable result/event semantics.
  - Verify `MfaProof.toString()` never contains the proof.
  - Verify SCIM create may omit local user ID while update/deactivate require an explicit local user ID.
  - Verify port methods expose only framework-free types.
- [ ] **Step 2: Run the identity test and verify failure**
  - Run: `.\mvnw.cmd -B -ntp -pl lucidx-common/lucidx-identity-spi -am -Dtest=IdentityContractTest -Dsurefire.failIfNoSpecifiedTests=false test`
  - Expected: FAIL because the module and contracts do not exist.
- [ ] **Step 3: Implement the identity SPI module**
  - Add the module to the reactor and BOM.
  - Use records, `List.copyOf`, `Map.copyOf`, `Objects.requireNonNull`, and explicit validation.
  - Keep the module free of Spring, Jackson, ORM, Servlet, Redis, and service dependencies.
- [ ] **Step 4: Run the identity test and verify pass**
  - Expected: all contract, redaction, immutability, and validation cases pass.
- [ ] **Step 5: Run dependency-policy validation**
  - Run: `python .github/scripts/check_build_policy.py`
  - Expected: R1/R6 boundaries pass for the new common module.

### Task 2: Metering and billing SPI contracts

**Files:**

- Create: `lucidx-common/lucidx-metering-spi/pom.xml`
- Create: `lucidx-common/lucidx-metering-spi/src/main/java/com/lucidx/common/metering/UsageEvent.java`
- Create: `lucidx-common/lucidx-metering-spi/src/main/java/com/lucidx/common/metering/UsageRecorder.java`
- Create: `lucidx-common/lucidx-metering-spi/src/main/java/com/lucidx/common/metering/QuotaWindow.java`
- Create: `lucidx-common/lucidx-metering-spi/src/main/java/com/lucidx/common/metering/QuotaDefinition.java`
- Create: `lucidx-common/lucidx-metering-spi/src/main/java/com/lucidx/common/metering/QuotaDecision.java`
- Create: `lucidx-common/lucidx-metering-spi/src/main/java/com/lucidx/common/metering/QuotaCenter.java`
- Create: `lucidx-common/lucidx-metering-spi/src/main/java/com/lucidx/common/metering/BillingLine.java`
- Create: `lucidx-common/lucidx-metering-spi/src/main/java/com/lucidx/common/metering/BillingSummary.java`
- Create: `lucidx-common/lucidx-metering-spi/src/main/java/com/lucidx/common/metering/BillingSummaryReader.java`
- Create: `lucidx-common/lucidx-metering-spi/src/test/java/com/lucidx/common/metering/MeteringContractTest.java`
- Modify: `pom.xml`
- Modify: `lucidx-dependencies/pom.xml`
- Modify: `.github/test-gates.json`

**Interfaces:**

- Produces `UsageEvent(String eventId, long tenantId, Instant occurredAt, String metricCode, BigDecimal quantity, String unit, String source, @Nullable String subjectId)`.
- Produces `UsageRecorder.record(UsageEvent)`.
- Produces quota definition/decision contracts and `QuotaCenter.evaluate(long tenantId, String metricCode, BigDecimal requested)`.
- Produces immutable billing read models and `BillingSummaryReader.find(long tenantId, YearMonth period)`.
- Does not produce payment, subscription, invoice issuance, or card handling contracts.

- [ ] **Step 1: Write failing metering contract tests**
  - Reject blank/oversized metric, unit, source, event ID, non-positive quantity, invalid tenant, null time, and negative quota.
  - Preserve `BigDecimal` scale and immutable billing lines.
  - Verify denied quota decisions expose a stable reason code and no sensitive data.
  - Verify billing summaries defensively copy lines and reject mixed currencies.
- [ ] **Step 2: Run the metering test and verify failure**
  - Run: `.\mvnw.cmd -B -ntp -pl lucidx-common/lucidx-metering-spi -am -Dtest=MeteringContractTest -Dsurefire.failIfNoSpecifiedTests=false test`
  - Expected: FAIL because the module and contracts do not exist.
- [ ] **Step 3: Implement the metering SPI module**
  - Add the module to the reactor and BOM.
  - Use `BigDecimal`, immutable records, and framework-free ports.
  - Keep billing read-only and independent from System core tables.
- [ ] **Step 4: Run the metering test and verify pass**
  - Expected: validation, quota, currency, immutability, and read-only boundary cases pass.
- [ ] **Step 5: Run dependency-policy validation**
  - Run: `python .github/scripts/check_build_policy.py`
  - Expected: R1/R6 boundaries pass for the new common module.

### Task 3: Fail-closed isolation strategy contracts and registry

**Files:**

- Modify: `lucidx-common/lucidx-tenant-spi/src/main/java/com/lucidx/common/tenant/TenantDescriptor.java`
- Create: `lucidx-common/lucidx-tenant-spi/src/main/java/com/lucidx/common/tenant/IsolationStrategyRegistry.java`
- Create: `lucidx-common/lucidx-tenant-spi/src/test/java/com/lucidx/common/tenant/TenantDescriptorTest.java`
- Create: `lucidx-common/lucidx-tenant-spi/src/test/java/com/lucidx/common/tenant/IsolationStrategyRegistryTest.java`
- Modify: `lucidx-starters/lucidx-orm-spring-boot-starter/src/main/java/com/lucidx/common/orm/autoconfigure/LxOrmAutoConfiguration.java`
- Modify: `lucidx-starters/lucidx-orm-spring-boot-starter/src/test/java/com/lucidx/common/orm/autoconfigure/LxOrmAutoConfigurationTest.java`
- Modify: `.github/test-gates.json`

**Interfaces:**

- Produces validated `TenantDescriptor` invariants: ROW has no physical location, SCHEMA requires a valid schema and no datasource key, DATASOURCE requires a valid key and no schema.
- Produces `IsolationStrategyRegistry(List<IsolationStrategy>)` with immutable strategy storage, duplicate-mode rejection, `supportedModes()`, and `require(IsolationMode)`.
- Produces an ORM auto-configured registry that always retains the default ROW strategy unless the `lxRowIsolationStrategy` bean is explicitly replaced.
- Does not implement SCHEMA or DATASOURCE switching.

- [ ] **Step 1: Write failing descriptor and registry tests**
  - Descriptor tests cover null/blank identity, unknown mode, ROW with location data, SCHEMA without/invalid schema, SCHEMA with datasource key, DATASOURCE without/invalid key, and DATASOURCE with schema.
  - Registry tests cover empty input, null strategy, duplicate mode, immutable input, supported modes, successful ROW selection, custom SCHEMA selection, and fail-closed unsupported mode.
  - ORM auto-configuration tests prove default ROW registration, custom SCHEMA coexistence, registry selection, duplicate-mode failure, and explicit ROW bean replacement.
- [ ] **Step 2: Run the new tests and verify failure**
  - Run: `.\mvnw.cmd -B -ntp -pl lucidx-starters/lucidx-orm-spring-boot-starter -am -Dtest=TenantDescriptorTest,IsolationStrategyRegistryTest,LxOrmAutoConfigurationTest -Dsurefire.failIfNoSpecifiedTests=false test`
  - Expected: FAIL because descriptor validation and registry do not exist.
- [ ] **Step 3: Implement descriptor validation and registry**
  - Validate and normalize descriptor location fields in the record constructor.
  - Build an immutable registry that rejects duplicate modes and throws for unsupported modes.
  - Update ORM auto-configuration to register the default ROW strategy by bean name and create the registry from all strategies.
- [ ] **Step 4: Run the new tests and verify pass**
  - Expected: ROW behavior remains unchanged; SCHEMA/DATASOURCE contracts fail closed until real adapters exist.
- [ ] **Step 5: Run architecture and dependency checks**
  - Run: `python .github/scripts/check_build_policy.py`
  - Expected: common SPI remains framework-free and ORM starter boundaries pass.

### Task 4: ADRs, feature-flag matrices, and pilot acceptance package

**Files:**

- Create: `docs/adr/README.md`
- Create: `docs/adr/ADR-0001-tenant-identity-provider-extension.md`
- Create: `docs/adr/ADR-0002-mfa-extension.md`
- Create: `docs/adr/ADR-0003-scim-extension.md`
- Create: `docs/adr/ADR-0004-ldap-saml-federation-extension.md`
- Create: `docs/adr/ADR-0005-metering-billing-boundary.md`
- Create: `docs/adr/ADR-0006-isolation-strategy-extension.md`
- Create: `docs/ops/PILOT_ACCEPTANCE.md`
- Modify: `docs/ops/EXTENSIONS.md`
- Modify: `docs/DDD-COLA架构编程规范.md`
- Modify: `docs/implementation/README.md`

**Interfaces:**

- Produces six ADRs with status `Proposed`, context, decision, non-goals, dependency direction, feature flag, test matrix, rollout/rollback, observability, and exit criteria.
- Produces reserved default-off flags for tenant IdP, MFA, SCIM, LDAP, SAML, metering, billing, SCHEMA isolation, and DATASOURCE isolation.
- Produces a pilot acceptance checklist for 2–3 real customers or internal business systems covering provisioning, permissions, code generation, files, notifications, audit, upgrade, recovery, security review, license review, artifact traceability, and commercial Go/No-Go.
- Explicitly states that Phase D delivers contracts and readiness only; no adapter, payment flow, subscription engine, or new isolation mode is implemented.

- [ ] **Step 1: Write the ADR index and capability ADRs**
  - Each identity capability gets its own ADR and test matrix.
  - Metering/billing ADR fixes the independent domain boundary and read-only billing contract.
  - Isolation ADR records ROW-only production status and the conditions required before SCHEMA/DATASOURCE implementation.
- [ ] **Step 2: Write the pilot acceptance package**
  - Include candidate selection, scope, data desensitization, test evidence, security/license review, artifact traceability, rollback, and Go/No-Go criteria.
  - Include a feature-flag matrix that defaults every Phase D capability to false.
- [ ] **Step 3: Update extension and architecture documentation**
  - Link the new SPI modules, ADRs, flags, and pilot checklist from existing operations docs.
  - Record that no Flyway migration or production behavior changed in Phase D.
- [ ] **Step 4: Run documentation and repository checks**
  - Run: `python .github/scripts/check_baseline.py`
  - Run: `git diff --check`
  - Expected: documentation links/paths are valid and no whitespace errors exist.

### Task 5: Full verification and independent review

**Files:**

- Modify: `docs/implementation/README.md`
- Modify: `.superpowers/sdd/2026-12-28-lucidx-phase-d-enterprise-extension-pilot/progress.md`

**Interfaces:**

- Produces final evidence for focused tests, full backend build, coverage, Java quality, dependency policy, secret/baseline/diff checks, and one independent read-only review.
- Produces a single implementer fix pass for Critical/Important findings and deferred Minor records.

- [ ] **Step 1: Run focused Phase D tests**
  - Run: `.\mvnw.cmd -B -ntp -pl lucidx-common/lucidx-identity-spi,lucidx-common/lucidx-metering-spi,lucidx-starters/lucidx-orm-spring-boot-starter -am test "-Dlucidx.testcontainers=true"`
  - Expected: all new contract, registry, auto-configuration, and existing ORM tests pass with zero skips.
- [ ] **Step 2: Run full backend verification**
  - Run: `.\mvnw.cmd -B -ntp clean verify "-Dlucidx.testcontainers=true"`
  - Expected: full reactor passes with zero failures/errors/skips.
- [ ] **Step 3: Run coverage and quality gates**
  - Run: `python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD`
  - Run: `cmd.exe /c ".\mvnw.cmd -B -ntp -f .github/quality/pom.xml validate"`
  - Run: `python .github/scripts/check_build_policy.py --exercise-enforcer`
  - Expected: required suites, common/domain/changed coverage, PMD, Checkstyle, and Enforcer pass.
- [ ] **Step 4: Run repository safety checks**
  - Run: `python .github/scripts/check_secrets.py`
  - Run: `python .github/scripts/check_secrets.py --staged`
  - Run: `python .github/scripts/check_baseline.py`
  - Run: `git diff --check`
  - Expected: zero secret violations, baseline pass, and no whitespace errors.
- [ ] **Step 5: Run one independent whole-change review**
  - Dispatch one fresh read-only reviewer with the plan, spec, ledger, and review focus.
  - Expected: findings are severity-graded; Critical/Important enter one fix pass, Minor findings are deferred.
- [ ] **Step 6: Apply one RED→GREEN fix pass and rerun affected gates**
  - Expected: every fixed finding has a failing regression first and a green suite afterward.
- [ ] **Step 7: Update implementation evidence and close the plan**
  - Record exact commands, counts, coverage, review outcome, rulings, and deferred minors.
  - Keep Phase D uncommitted unless explicitly requested.

## Execution Notes

- Phase D is executed inline with one final independent reviewer.
- The ledger records every ruling, RED→GREEN proof, verification command, and deferred Minor finding.
- No Git commit, push, branch change, or merge is part of this plan unless the user explicitly requests it.
