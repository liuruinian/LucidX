# LucidX Phase C Operations and Developer Closure Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Complete the Phase C operational and developer loop: versioned API-Key master keys, sensitive-read audit with tamper-evident archives, an API-Key-authenticated developer portal, notification-center improvements, and safe file management enhancements.

**Architecture:** Preserve the existing COLA/BFF/JWT/ROW boundaries. API-Key management remains BFF-authenticated; the developer portal uses API-Key HMAC authentication directly and never uses the BFF browser session. Operational changes are additive, feature-flagged where they affect persisted formats, and keep append-only Flyway migrations.

**Tech Stack:** Java 21, Spring Boot 4.1.3, Spring Framework 7, Jakarta EE 11, PostgreSQL 16, MyBatis-Plus, Vue 3, TypeScript, Vite, Pinia, Reka UI, TanStack Table, Vitest, Playwright.

**Spec:** [LucidX SaaS 平台成熟化设计](../specs/2026-12-24-lucidx-saas-maturity-design.md)

## Global Constraints

- Java 21, Spring Boot 4.1.3, Spring Framework 7, Jakarta EE 11, Servlet 6.1.
- PostgreSQL 16 + ROW remains the only declared isolation mode.
- Flyway migrations are append-only; V17 is the current latest, so new migrations start at V18.
- Service-to-service dependencies remain limited to `lucidx-api-*`.
- Browser admin authentication remains BFF HttpOnly Cookie + CSRF.
- OpenAPI and developer-portal authentication must use API Key HMAC, never BFF browser-session authentication.
- Reuse Vue 3, TypeScript, Vite, Pinia, Reka UI, TanStack Table, Playwright, and semantic tokens.
- Accessibility target remains WCAG 2.2 AA, including keyboard operation, focus management, status announcements and reduced motion.
- New behavior requires a failing test before implementation; Bug fixes require a reproduced regression.
- Do not mutate Git unless explicitly requested. Phase B commit `bdeffcc` is the baseline; Phase C remains uncommitted unless the user asks.

## Review Focus

- A legacy `AK:v1` secret must remain decryptable after key rotation, while an unknown key ID or wrong key must fail without leaking key material or ciphertext.
- Re-encryption must skip an active APISIX synchronization lease without changing its owner, action, deadline, status, or remote credential state.
- Audit sampling and fail-open behavior must not accidentally turn a failed low-risk read into a business failure, while configured high-risk reads must still fail closed.
- Archive verification must detect modified event bodies, reordered entries, deleted links and broken chain anchors, not merely recompute hashes over tampered data.
- Developer-portal requests with a valid BFF session but invalid/missing API-Key HMAC must be rejected; valid API-Key HMAC must expose only that key's tenant, status, bound user and authorized routes.
- File preview must reject active content and oversized or corrupt objects, preserve tenant/data-scope checks, and never bypass digest verification.
- Notification unread counts, batch read and channel status must be scoped to the current recipient and must not expose another user's delivery receipts.

---

### Task 1: Versioned API-Key secret envelope and key ring

**Files:**

- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/config/ApiKeyProperties.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/support/ApiKeySecretCipher.java`
- Modify: `lucidx-services/lucidx-system/src/main/resources/application.yaml`
- Modify: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/service/support/ApiKeySecretCipherTest.java`

**Interfaces:**

- Produces: `ApiKeySecretCipher(ApiKeyProperties)` and a testable constructor accepting current key ID, current Base64 key, previous-key map and versioned-write flag.
- Produces: `configured()`, `currentKeyId()`, `encrypt(String)`, `decrypt(String)`, `reencrypt(String)`, `verify(String)`, `requiresReencryption(String)`.
- Produces configuration keys `lucidx.apikey.current-key-id`, `previous-keys`, and `versioned-envelope-enabled`.

- [ ] **Step 1: Extend the cipher tests with failing versioned-envelope cases**
  - Legacy `AK:v1` decrypts with the key registered as `v1`.
  - Versioned writes use `AK:v2:<keyId>:<Base64(iv + ciphertext + tag)>`.
  - Current and previous key IDs both decrypt; unknown key ID fails.
  - Wrong key fails with a sanitized `ServiceException` and no ciphertext/key material in the message.
  - Invalid/blank key IDs, invalid Base64 and non-32-byte keys fail closed.
  - `versioned-envelope-enabled=false` preserves legacy writes; `true` writes v2.
  - `reencrypt` upgrades legacy/old-key ciphertext to the current v2 envelope; `verify` proves decryptability; `requiresReencryption` identifies legacy or non-current key IDs.
- [ ] **Step 2: Run the cipher test and verify failure**
  - Run: `.\mvnw.cmd -B -ntp -pl lucidx-services/lucidx-system -Dtest=ApiKeySecretCipherTest test`
  - Expected: FAIL because v2 constructors/methods and key-ring configuration do not exist.
- [ ] **Step 3: Implement the key ring and envelope codec**
  - Keep the existing single-string constructor as a compatibility delegate using key ID `v1` and legacy writes.
  - Validate the complete ring at construction; store immutable defensive copies.
  - Use AES-256-GCM with a fresh 12-byte IV and 128-bit tag for every write.
  - Decrypt legacy v1 through the `v1` ring entry and v2 through its embedded key ID.
- [ ] **Step 4: Run the cipher test and verify pass**
  - Expected: all legacy and versioned cases pass with no secret-bearing output.

### Task 2: Lease-preserving batch re-encryption, verification and rollback

**Files:**

- Create: `lucidx-deploy/sql/migration/V18__api_key_secret_revision.sql`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/domain/gateway/ApiKeyBindGateway.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/gateway/impl/ApiKeyBindGatewayImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/mapper/ApiKeyBindMapper.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/ApiKeySecretMaintenanceService.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/ApiKeySecretMaintenanceTransactionService.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/dto/ApiKeySecretMaintenanceCmd.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/vo/ApiKeySecretMaintenanceVO.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/adapter/web/ApiKeyController.java`
- Create: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/ApiKeySecretMaintenanceIntegrationTest.java`

**Interfaces:**

- Consumes: Task 1 cipher API.
- Produces: `ApiKeyBindGateway.updateSecretCipher(long id, long expectedVersion, String expectedCipher, String newCipher)` returning `boolean` without touching sync fields.
- Produces: `reencryptBatch(int limit)`, `verifyBatch(int limit)`, `rollbackBatch(int limit)` returning scanned/updated/deferred/failed counts.
- Produces authenticated admin endpoints under `/system/apikey/secret-maintenance/**`.

- [ ] **Step 1: Write failing persistence and lease tests**
  - Successful re-encryption stores the previous ciphertext in revision history, updates only `secret_key`/`version`, preserves plaintext, and writes an audit event.
  - An active lease causes a deferred result and leaves owner/action/deadline/status untouched; no APISIX call occurs.
  - A stale version or changed ciphertext cannot overwrite newer state.
  - Rollback restores the latest prior ciphertext only when it still verifies, and records rollback audit/history.
  - Verification reports corrupt or unknown-key ciphertext without logging it.
  - Tenant A cannot re-encrypt, verify or roll back Tenant B rows.
- [ ] **Step 2: Run the new integration test and verify failure**
  - Expected: FAIL because migration, gateway method and maintenance services do not exist.
- [ ] **Step 3: Implement append-only history and conditional maintenance updates**
  - Add V18 history with bind/tenant identity, old/new ciphertext, digests, actor and rollback timestamp.
  - Perform history + conditional update + audit in one short transaction.
  - Iterate cross-tenant references only for platform-wide operators; re-enter each target tenant before reading or writing ciphertext.
  - Never claim, invalidate, settle or remotely synchronize an APISIX lease during master-key re-encryption.
- [ ] **Step 4: Run the integration test and verify pass**
  - Expected: lease, rollback, audit and tenant-isolation cases pass.

### Task 3: Configurable sensitive-read audit policies

**Files:**

- Modify: `lucidx-common/lucidx-audit-spi/src/main/java/com/lucidx/common/audit/Audited.java`
- Create: `lucidx-common/lucidx-audit-spi/src/main/java/com/lucidx/common/audit/AuditSensitivity.java`
- Create: `lucidx-common/lucidx-audit-spi/src/main/java/com/lucidx/common/audit/AuditFailurePolicy.java`
- Modify: `lucidx-common/lucidx-audit-spi/src/main/java/com/lucidx/common/audit/AuditEvent.java`
- Modify: `lucidx-starters/lucidx-audit-spring-boot-starter/src/main/java/com/lucidx/common/audit/property/AuditProperties.java`
- Modify: `lucidx-starters/lucidx-audit-spring-boot-starter/src/main/java/com/lucidx/common/audit/aspect/AuditAspect.java`
- Modify: `lucidx-starters/lucidx-audit-spring-boot-starter/src/main/java/com/lucidx/common/audit/autoconfigure/AuditAutoConfiguration.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/impl/UserQueryServiceImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/impl/RoleQueryServiceImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/impl/ApiKeyQueryServiceImpl.java`
- Create: `lucidx-starters/lucidx-audit-spring-boot-starter/src/test/java/com/lucidx/common/audit/aspect/AuditAspectPolicyTest.java`
- Modify: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/AuditIntegrationTest.java`

**Interfaces:**

- Produces: `Audited.sensitivity()`, `sampleRate()`, `retentionDays()`, `failurePolicy()`.
- Produces operation-keyed `AuditProperties` overrides for sampling, retention and failure policy.
- Produces audit metadata keys `sampleRate`, `retentionDays`, and `archivePolicy`.

- [ ] **Step 1: Write failing policy tests**
  - `sampleRate=0` performs the read without an audit event; `100` always records it.
  - A low-risk `FAIL_OPEN` read returns its result when the sink fails and logs only sanitized error metadata.
  - A high-risk `FAIL_CLOSED` read throws when its success audit cannot be written.
  - Business failures preserve the original exception; failure-audit errors never replace it.
  - User detail, role grant view and API-Key detail/credential/authorization reads emit their configured operations and target IDs without serializing returned DTOs or secrets.
- [ ] **Step 2: Run the policy tests and verify failure**
  - Expected: FAIL because the annotation and aspect have no policy model.
- [ ] **Step 3: Implement policy resolution and fail-open read handling**
  - Preserve existing same-transaction fail-closed behavior for mutations.
  - For fail-open reads, execute the read first and append audit in an independent transaction; swallow only audit failure, never business failure.
  - Resolve annotation defaults with operation-keyed property overrides and validate rates/retention ranges.
  - Use deterministic event-ID sampling so tests and production do not depend on wall clock or sleep.
- [ ] **Step 4: Run audit unit and PostgreSQL integration tests**
  - Expected: policy, annotation and persistence cases pass.

### Task 4: Tamper-evident audit archive, verification and export

**Files:**

- Create: `lucidx-deploy/sql/migration/V19__audit_archive_chain.sql`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/AuditArchiveService.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/vo/AuditArchiveVerificationVO.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/gateway/impl/AuditBatchWriter.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/domain/gateway/AuditGateway.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/gateway/impl/AuditGatewayImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/AuditBackgroundTasks.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/adapter/web/AuditController.java`
- Modify: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/AuditIntegrationTest.java`

**Interfaces:**

- Produces: `AuditArchiveService.archivePending(int limit)`, `verifyChain(@Nullable Long tenantId, long fromSequence, long toSequence)`, `exportChain(@Nullable Long tenantId, long fromSequence, long toSequence)`.
- Produces `POST /system/audit/archive/verify` and `GET /system/audit/archive/export`.
- Archive entries contain `chainId`, `sequence`, `eventId`, `previousHash`, `entryHash`, canonical event JSON and archive timestamp.

- [ ] **Step 1: Write failing archive tests**
  - New aggregated events receive monotonically increasing per-chain sequence numbers and SHA-256 links.
  - Verification succeeds for an intact chain and fails for modified JSON, changed previous hash, reordered sequence, deleted middle entry or wrong genesis anchor.
  - Duplicate event delivery does not create a second archive entry.
  - Tenant-scoped verification/export cannot read another tenant's chain; platform operators can select a tenant explicitly.
  - Export includes enough sequence/hash evidence to independently verify the exported segment.
- [ ] **Step 2: Run archive tests and verify failure**
  - Expected: FAIL because the archive schema and service do not exist.
- [ ] **Step 3: Implement chain persistence and verification**
  - Use chain ID `tenant:<id>` for tenant events and `global` for events without a tenant.
  - Serialize chain append with a PostgreSQL transaction-scoped advisory lock and genesis hash of 64 zeroes.
  - Hash `previousHash + "\n" + sequence + "\n" + canonicalEventJson`.
  - Keep archive retention separate from query-event retention; never rewrite historical archive rows.
  - Add bounded scheduled verification with sanitized failure logging and metrics.
- [ ] **Step 4: Run archive integration tests and verify pass**
  - Expected: tamper, isolation, idempotency and export cases pass.

### Task 5: API-Key-authenticated OpenAPI developer portal

**Files:**

- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/config/DeveloperPortalProperties.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/adapter/security/DeveloperPortalSecurityConfiguration.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/adapter/security/ApiKeyHmacAuthenticationFilter.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/DeveloperPortalService.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/vo/DeveloperPortalProfileVO.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/vo/DeveloperPortalRouteVO.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/adapter/web/DeveloperPortalController.java`
- Create: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/adapter/security/ApiKeyHmacAuthenticationFilterTest.java`
- Create: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/DeveloperPortalIntegrationTest.java`
- Create: `lucidx-fe/src/api/developer.ts`
- Create: `lucidx-fe/src/composables/useDeveloperPortal.ts`
- Create: `lucidx-fe/src/views/developer/DeveloperPortalView.vue`
- Create: `lucidx-fe/src/views/developer/DeveloperPortalView.test.ts`
- Modify: `lucidx-fe/src/router/index.ts`
- Modify: `lucidx-fe/src/composables/useApiKeySign.ts`
- Modify: `lucidx-fe/src/types/saas.ts`

**Interfaces:**

- Produces `GET /openapi/developer/profile`, `GET /openapi/developer/routes`, and `POST /openapi/developer/verify`.
- All three endpoints require APISIX-compatible HMAC headers and establish tenant context from the verified API-Key binding.
- Produces `createApisixHmacHeaders({ appKey, secret, method, path, date, gatewayUrl })` with configurable gateway URL.

- [ ] **Step 1: Write failing backend authentication and portal tests**
  - Missing, malformed, stale, replayed or wrongly signed HMAC requests return 401 and never reach the controller.
  - Valid HMAC loads only the matching active binding, active tenant and active bound user.
  - Disabled key, unbound key, disabled user, expired tenant or unauthorized route is rejected or omitted.
  - BFF cookies and JWTs are not accepted by `/openapi/developer/**`.
  - Profile/routes expose no Secret, ciphertext, internal endpoint, Actuator route or cross-tenant data.
  - Verification calls only a caller-supplied authorized route through the configured gateway and returns sanitized status/body evidence.
- [ ] **Step 2: Run backend tests and verify failure**
  - Expected: FAIL because no developer-portal filter/controller exists.
- [ ] **Step 3: Implement direct API-Key HMAC authentication and scoped portal queries**
  - Add a dedicated ordered security chain for `/openapi/developer/**`; do not add these paths to BFF proxy or JWT permit-all behavior.
  - Validate signature with constant-time comparison, bounded clock skew, method/path/date canonicalization and a replay cache keyed by AppKey + signature with expiry.
  - Set a request-scoped `LxTenant` from the verified binding and clear it in `finally`.
  - Derive routes from existing binding authorization and active route state.
- [ ] **Step 4: Write failing frontend portal tests**
  - Public route does not call BFF session restore.
  - AppKey/Secret stay in memory only, are never persisted, and can be cleared.
  - HMAC requests use the configurable gateway URL and display copyable curl, error codes, rate-limit guidance and verification result.
  - Keyboard-only flow, visible focus, status announcements, 390px layout and reduced-motion behavior pass.
- [ ] **Step 5: Run frontend tests and verify failure**
  - Expected: FAIL because the portal route/view/API do not exist.
- [ ] **Step 6: Implement the portal UI and run backend/frontend tests**
  - Reuse semantic tokens and `Lx*` components; do not introduce a second design system.

### Task 6: Notification preferences, unread state, batch read and channel status

**Files:**

- Create: `lucidx-deploy/sql/migration/V20__notification_center.sql`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/dto/InboxPageQuery.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/dto/NotificationPreferenceCmd.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/vo/InboxSummaryVO.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/vo/NotificationChannelStatusVO.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/InboxService.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/domain/gateway/InboxGateway.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/gateway/impl/InboxGatewayImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/mapper/InboxMapper.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/adapter/web/InboxController.java`
- Modify: `lucidx-fe/src/api/saas.ts`
- Modify: `lucidx-fe/src/types/saas.ts`
- Modify: `lucidx-fe/src/views/system/notification/index.vue`
- Create: `lucidx-fe/src/views/system/notification/index.test.ts`
- Create: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/NotificationCenterIntegrationTest.java`

**Interfaces:**

- Produces `GET /system/notification/summary`, `PUT /system/notification/read-all`, `GET/PUT /system/notification/preferences`.
- Produces `InboxGateway.page(long recipient, InboxPageQuery query)`, `unreadCount(long recipient)`, `markReadAll(long recipient)`, `channelStatuses(long recipient)`, `preferences(long recipient)`, `savePreferences(long recipient, List<NotificationPreferenceCmd>)`.
- Produces frontend `getInboxSummary`, `markAllMessagesRead`, `getNotificationPreferences`, `saveNotificationPreferences`.

- [ ] **Step 1: Write failing notification backend tests**
  - Unread count and batch read are idempotent and scoped to `owner_user_id`.
  - Keyword, notification type and read-state filters compose with pagination and whitelisted sorting.
  - Preferences validate channel/type values and never affect another user.
  - Channel status reports only the current user's IN_APP/SMTP/WEBHOOK delivery/receipt state and preserves dead-letter visibility.
  - Existing receipts, retry and dead-letter tables remain intact.
- [ ] **Step 2: Run notification tests and verify failure**
  - Expected: FAIL because summary/preference/type-filter contracts do not exist.
- [ ] **Step 3: Implement V20 and notification query/command paths**
  - Add notification type with a safe legacy default and a per-user channel/type preference table.
  - Keep channel status read-only and derive it from outbox/receipt records.
  - Use bounded batch updates and preserve existing delivery semantics.
- [ ] **Step 4: Write failing frontend tests**
  - Unread badge, type/read filters, batch read, preference dialog and channel-status region render accessible names and status updates.
  - Empty state distinguishes no messages from no filter matches.
  - 390px layout has no horizontal overflow and all actions are keyboard reachable.
- [ ] **Step 5: Implement the notification UI and run tests**
  - Expected: backend and frontend notification suites pass.

### Task 7: File search, detail, safe preview and resumable upload UX

**Files:**

- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/dto/FilePageQuery.java`
- Create: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/vo/FilePreview.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/FileService.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/domain/gateway/FileGateway.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/gateway/impl/FileGatewayImpl.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/infrastructure/mapper/FileObjectMapper.java`
- Modify: `lucidx-services/lucidx-system/src/main/java/com/lucidx/system/adapter/web/FileController.java`
- Modify: `lucidx-fe/src/api/saas.ts`
- Modify: `lucidx-fe/src/types/saas.ts`
- Modify: `lucidx-fe/src/views/system/file/index.vue`
- Create: `lucidx-fe/src/views/system/file/index.test.ts`
- Create: `lucidx-services/lucidx-system/src/test/java/com/lucidx/system/app/FilePreviewIntegrationTest.java`

**Interfaces:**

- Produces `FileService.detail(long id)` and `FileService.preview(long id)`.
- Produces `GET /system/file/{id}` and `GET /system/file/{id}/preview`.
- Produces `uploadFile(file, { signal, onProgress })` with Axios abort and upload progress.

- [ ] **Step 1: Write failing file backend tests**
  - Keyword and media-type filters compose with pagination/sorting and preserve tenant/data-scope isolation.
  - Detail returns metadata only and never object bytes or object keys.
  - Preview allows only bounded UTF-8 text, PNG and JPEG after metadata authorization, size check, object read and SHA-256 verification.
  - SVG, HTML, active content, corrupt digest, oversized object and cross-tenant access are rejected.
  - Download and preview never perform object I/O inside a database transaction.
- [ ] **Step 2: Run file tests and verify failure**
  - Expected: FAIL because detail/preview/filter contracts do not exist.
- [ ] **Step 3: Implement file query and preview paths**
  - Reuse the existing short-transaction metadata pattern and audit completion.
  - Decode text with strict UTF-8 reporting; set `nosniff`, `no-store` and a restrictive CSP on preview responses.
  - Do not add schema changes unless a test proves one is required.
- [ ] **Step 4: Write failing frontend upload/preview tests**
  - Search/type filters sync to URL state through `useTable`.
  - Upload exposes percentage, cancel and retry; retry reuses the selected file without persisting it.
  - Detail and preview dialogs manage focus, close on Escape, announce loading/errors and avoid rendering active content.
- [ ] **Step 5: Implement the file UI and run tests**
  - Expected: backend and frontend file suites pass.

### Task 8: Phase C regression, documentation and independent review

**Files:**

- Modify: `docs/implementation/README.md`
- Modify: `.superpowers/sdd/2026-12-24-lucidx-phase-c-operations-developer-closure/progress.md`

- [ ] **Step 1: Run focused and full backend gates**
  - `.\mvnw.cmd -B -ntp -pl lucidx-services/lucidx-system -Dtest=ApiKeySecretCipherTest,ApiKeySecretMaintenanceIntegrationTest,AuditIntegrationTest,DeveloperPortalIntegrationTest,NotificationCenterIntegrationTest,FilePreviewIntegrationTest test`
  - `.\mvnw.cmd -B -ntp -f .github/quality/pom.xml validate`
  - `.\mvnw.cmd -B -ntp clean verify "-Dlucidx.testcontainers=true"`
  - `python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD`
- [ ] **Step 2: Run full frontend gates**
  - `npm.cmd --prefix lucidx-fe run type-check`
  - `npm.cmd --prefix lucidx-fe run lint`
  - `npm.cmd --prefix lucidx-fe run test:unit`
  - `npm.cmd --prefix lucidx-fe run format:check`
  - `npm.cmd --prefix lucidx-fe run build`
  - `npm.cmd --prefix lucidx-fe run test:e2e:fixtures`
- [ ] **Step 3: Run repository safety and drift gates**
  - `python .github/scripts/check_secrets.py`
  - `python .github/scripts/check_baseline.py`
  - `python .github/scripts/check_generated_artifacts.py --require-installed --standalone`
  - `python -m unittest discover -s .github/scripts -p 'test_*.py'`
  - `git diff --check`
- [ ] **Step 4: Update implementation evidence**
  - Record exact commands, counts, environment limitations, migration order and rollback notes without secrets or production data.
- [ ] **Step 5: Independent whole-change review**
  - Dispatch one read-only reviewer against the complete Phase C diff, spec, plan and ledger.
  - Fix all Critical/Important findings with RED→GREEN regression tests and rerun affected suites.
  - Record Minor findings as deferred; do not commit Phase C unless explicitly requested.

## Migration and Rollback Order

1. Apply V18–V20 before deploying services that use the new columns/tables.
2. Deploy cipher key-ring support with `versioned-envelope-enabled=false`; register the old key as `v1`.
3. Run verification and batch re-encryption, inspect audit evidence, then enable v2 writes.
4. Keep previous keys until verification and rollback windows expire; remove them only after all legacy ciphertext is gone.
5. Roll back application code before removing any V18–V20 object; archive and secret-revision history must be retained for the approved evidence window.

## Execution Notes

- Phase C is implemented inline with one final independent reviewer.
- The ledger records every ruling, RED→GREEN proof, verification command and deferred Minor finding.
- No Git commit, push, branch change or merge is part of this plan unless the user explicitly requests it.
