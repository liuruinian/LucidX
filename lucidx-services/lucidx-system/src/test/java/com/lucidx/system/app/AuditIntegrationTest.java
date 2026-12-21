package com.lucidx.system.app;

import com.lucidx.common.audit.AuditActor;
import com.lucidx.common.audit.AuditActorProvider;
import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.audit.aspect.AuditAspect;
import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.AuditPageQuery;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.service.AuditService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.domain.gateway.AuditGateway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.*;

@DisplayName("审计持久化与查询端到端")
class AuditIntegrationTest extends AbstractPersistenceIntegrationTest {

    private static final long TENANT_A = 9201L;
    private static final long TENANT_B = 9202L;
    private static final LxTenant A = LxTenant.of(TENANT_A, "audit-a", IsolationMode.ROW, 0L);
    private static final LxTenant B = LxTenant.of(TENANT_B, "audit-b", IsolationMode.ROW, 0L);
    private static final LxTenant PLATFORM = LxTenant.platformWide(1L, "platform", 0L);

    @Autowired
    AuditService auditService;
    @Autowired
    AuditGateway auditGateway;
    @Autowired
    AuditProperties auditProperties;
    @Autowired
    AuditAspect auditAspect;
    @Autowired
    AuditActorProvider auditActorProvider;
    @Autowired
    UserCommandService userCommandService;
    @Autowired
    PlatformTransactionManager transactions;

    private static UserCreateCmd userCmd(String username, String password) {
        UserCreateCmd cmd = new UserCreateCmd();
        cmd.setUsername(username);
        cmd.setPassword(password);
        cmd.setNickname(username + "-nick");
        return cmd;
    }

    private static Jwt jwt(String subject) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("test-token").header("alg", "none").subject(subject)
            .issuedAt(now).expiresAt(now.plusSeconds(300)).build();
    }

    private static AuditEvent systemEvent(long tenantId, String operation, AuditEvent.Outcome outcome,
                                          String targetId, Map<String, String> metadata) {
        return new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.SYSTEM, tenantId,
            AuditEvent.Kind.USER, "10001", "20002", operation, "USER", targetId, outcome,
            Instant.now(), "4bf92f3577b34da6a3ce929d0e0e4736", metadata);
    }

    private static AuditEvent authEvent(long tenantId, String operation, String reason) {
        return new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.AUTH, tenantId,
            AuditEvent.Kind.UNKNOWN, null, null, operation, "USER", null,
            AuditEvent.Outcome.FAILURE, Instant.now(), null,
            Map.of("subjectHash", AuditJson.hash("audit-a|alice"), "reasonCode", reason));
    }

    private static AuditEvent bffEvent(long tenantId, String operation) {
        return new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.BFF, tenantId,
            AuditEvent.Kind.UNKNOWN, null, null, operation, "USER", null,
            AuditEvent.Outcome.SUCCESS, Instant.now(), null,
            Map.of("ipHash", AuditJson.hash("127.0.0.1"), "reasonCode", "SUCCESS"));
    }

    @BeforeEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        jdbcTemplate.execute("truncate table lx_sys_audit_outbox, lx_sys_audit_receipt, lx_sys_audit_event");
        jdbcTemplate.execute("truncate table lx_sys_user_role, lx_sys_user_department, lx_sys_user_post, lx_sys_user");
        ensureTenant(TENANT_A, "audit-a");
        ensureTenant(TENANT_B, "audit-b");
        ensureTenant(1L, "platform");
        auditProperties.setRetentionDays(90);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
        auditProperties.setRetentionDays(90);
    }

    @Test
    @DisplayName("审计切面与系统发送源已装配，主体提供者只读取可信 JWT 与租户上下文")
    void auditBeansShouldBeWired() {
        assertThat(auditAspect).isNotNull();
        assertThat(auditActorProvider).isNotNull();
        assertThat(TenantContextHolder.getOrNull()).isNull();
        assertThat(auditActorProvider.currentActor()).isEqualTo(AuditActor.unknown(null));

        Jwt jwt = jwt("10001");
        SecurityContextHolder.getContext().setAuthentication(
            new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("system:user:create"))));
        AuditActor actor = TenantContextHolder.callWith(
            LxTenant.actingAs(A, "20002"), auditActorProvider::currentActor);
        assertThat(actor.tenantId()).isEqualTo(TENANT_A);
        assertThat(actor.kind()).isEqualTo(AuditEvent.Kind.USER);
        assertThat(actor.actorId()).isEqualTo("10001");
        assertThat(actor.actingBy()).isEqualTo("20002");
    }

    @Test
    @DisplayName("业务成功：outbox 与业务同事务提交，汇聚后进入事件表且不保存密码或请求载荷")
    void successfulCommandShouldWriteOutboxThenAggregate() {
        long userId = as(A, "10001", () -> userCommandService.create(userCmd("audit-alice", "Passw0rd!")));

        List<String> outbox = outboxJson();
        assertThat(outbox).hasSize(1);
        AuditEvent queued = AuditJson.decode(outbox.get(0));
        assertThat(queued.source()).isEqualTo(AuditEvent.Source.SYSTEM);
        assertThat(queued.outcome()).isEqualTo(AuditEvent.Outcome.SUCCESS);
        assertThat(queued.operation()).isEqualTo("system:user:create");
        assertThat(queued.targetType()).isEqualTo("USER");
        assertThat(queued.targetId()).isEqualTo(String.valueOf(userId));
        assertThat(queued.tenantId()).isEqualTo(TENANT_A);
        assertThat(queued.actorKind()).isEqualTo(AuditEvent.Kind.USER);
        assertThat(queued.actorId()).isEqualTo("10001");
        assertThat(outbox.get(0)).doesNotContain("Passw0rd!").doesNotContain("audit-alice");

        assertThat(auditService.collect()).isEqualTo(1);
        assertThat(outboxJson()).isEmpty();
        assertThat(count("lx_sys_audit_event")).isEqualTo(1L);
        assertThat(count("lx_sys_audit_receipt")).isEqualTo(1L);

        var page = inTenant(A, () -> {
            AuditPageQuery query = new AuditPageQuery();
            query.setPageNum(1);
            query.setPageSize(10);
            return auditService.page(query);
        });
        assertThat(page.total()).isEqualTo(1L);
        assertThat(page.records().get(0).eventId()).isEqualTo(queued.eventId());
        assertThat(page.records().get(0).actorId()).isEqualTo("10001");
        assertThat(page.records().get(0).targetId()).isEqualTo(String.valueOf(userId));
        assertThat(page.records().get(0).receivedAt()).isNotNull();
    }

    @Test
    @DisplayName("业务失败：业务事务回滚，失败审计在独立事务持久化并保留异常类型与目标")
    void failedCommandShouldRollbackBusinessButKeepFailureOutbox() {
        as(A, "10001", () -> userCommandService.create(userCmd("audit-alice", "Passw0rd!")));
        assertThat(auditService.collect()).isEqualTo(1);
        jdbcTemplate.update("delete from lx_sys_audit_event");
        jdbcTemplate.update("delete from lx_sys_audit_receipt");

        assertThatThrownBy(() -> as(A, "10001", () -> userCommandService.create(userCmd("audit-alice", "Passw0rd!"))))
            .isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.CONFLICT.getCode());

        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from lx_sys_user where username = 'audit-alice'", Long.class)).isEqualTo(1L);
        List<String> outbox = outboxJson();
        assertThat(outbox).hasSize(1);
        AuditEvent failure = AuditJson.decode(outbox.get(0));
        assertThat(failure.outcome()).isEqualTo(AuditEvent.Outcome.FAILURE);
        assertThat(failure.operation()).isEqualTo("system:user:create");
        assertThat(failure.tenantId()).isEqualTo(TENANT_A);
        assertThat(failure.targetId()).isNull();
        assertThat(failure.metadata()).containsEntry("errorType", "ServiceException");
        assertThat(outbox.get(0)).doesNotContain("Passw0rd!");

        assertThat(auditService.collect()).isEqualTo(1);
        assertThat(count("lx_sys_audit_event")).isEqualTo(1L);
    }

    @Test
    @DisplayName("outbox 必须依附真实事务：无事务拒绝，回滚时 outbox 一起消失")
    void outboxShouldParticipateInBusinessTransaction() {
        AuditEvent event = systemEvent(TENANT_A, "system:user:delete", AuditEvent.Outcome.SUCCESS,
            "3100", Map.of());
        assertThatThrownBy(() -> auditGateway.appendOutbox(event))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("必须与业务同事务");

        TransactionTemplate template = new TransactionTemplate(transactions);
        assertThatThrownBy(() -> template.executeWithoutResult(status -> {
            auditGateway.appendOutbox(event);
            throw new IllegalStateException("rollback after outbox");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(outboxJson()).isEmpty();
    }

    @Test
    @DisplayName("幂等汇聚：相同事件重复投递只确认一次；同 ID 不同内容冲突且整批回滚不覆盖")
    void ingestShouldBeIdempotentAndRejectConflictsAtomically() {
        AuditEvent auth = authEvent(TENANT_A, "auth:credential", "INVALID_CREDENTIALS");
        assertThat(auditService.ingest(AuditEvent.Source.AUTH, List.of(auth)))
            .containsExactly(auth.eventId());
        assertThat(auditService.ingest(AuditEvent.Source.AUTH, List.of(auth)))
            .containsExactly(auth.eventId());
        assertThat(count("lx_sys_audit_event")).isEqualTo(1L);
        assertThat(count("lx_sys_audit_receipt")).isEqualTo(1L);

        AuditEvent conflict = new AuditEvent(auth.eventId(), AuditEvent.Source.AUTH, TENANT_A,
            AuditEvent.Kind.UNKNOWN, null, null, "auth:credential", "USER", null,
            AuditEvent.Outcome.SUCCESS, auth.occurredAt(), auth.traceId(), auth.metadata());
        AuditEvent fresh = bffEvent(TENANT_A, "bff:refresh");
        assertThatCode(() -> auditService.ingest(AuditEvent.Source.AUTH, List.of(auth)))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> auditService.ingest(AuditEvent.Source.BFF, List.of(fresh, conflict)))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("来源");
        assertThat(count("lx_sys_audit_event")).isEqualTo(1L);

        AuditEvent conflictSameSource = new AuditEvent(auth.eventId(), AuditEvent.Source.AUTH, TENANT_A,
            AuditEvent.Kind.UNKNOWN, null, null, "auth:credential", "USER", null,
            AuditEvent.Outcome.SUCCESS, auth.occurredAt(), auth.traceId(), auth.metadata());
        AuditEvent freshSameSource = authEvent(TENANT_A, "auth:credential", "SUCCESS");
        assertThatThrownBy(() -> auditService.ingest(AuditEvent.Source.AUTH,
            List.of(freshSameSource, conflictSameSource)))
            .isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.CONFLICT.getCode());

        assertThat(count("lx_sys_audit_event")).isEqualTo(1L);
        assertThat(count("lx_sys_audit_receipt")).isEqualTo(1L);
        String original = jdbcTemplate.queryForObject(
            "select event_json::text from lx_sys_audit_event where event_id = ?", String.class,
            UUID.fromString(auth.eventId()));
        assertThat(AuditJson.decode(original).outcome()).isEqualTo(AuditEvent.Outcome.FAILURE);
    }

    @Test
    @DisplayName("来源校验：伪造来源、系统来源汇聚、空批次、超大批次和未来时间均拒绝")
    void ingestShouldValidateBatchAndTime() {
        AuditEvent auth = authEvent(TENANT_A, "auth:credential", "SUCCESS");

        assertThatThrownBy(() -> auditService.ingest(AuditEvent.Source.SYSTEM, List.of(auth)))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> auditService.ingest(AuditEvent.Source.BFF, List.of(auth)))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> auditService.ingest(AuditEvent.Source.AUTH, List.of()))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> auditService.ingest(AuditEvent.Source.AUTH, null))
            .isInstanceOf(ServiceException.class);
        List<AuditEvent> tooMany = new ArrayList<>();
        for (int index = 0; index < 51; index++) tooMany.add(authEvent(TENANT_A, "auth:credential", "SUCCESS"));
        assertThatThrownBy(() -> auditService.ingest(AuditEvent.Source.AUTH, tooMany))
            .isInstanceOf(ServiceException.class);
        assertThatCode(() -> auditService.ingest(AuditEvent.Source.AUTH, List.of(auth)))
            .doesNotThrowAnyException();

        AuditEvent future = new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.AUTH, TENANT_A,
            AuditEvent.Kind.UNKNOWN, null, null, "auth:credential", "USER", null,
            AuditEvent.Outcome.FAILURE, Instant.now().plus(10, ChronoUnit.MINUTES), null,
            Map.of("reasonCode", "ERROR"));
        assertThatThrownBy(() -> auditService.ingest(AuditEvent.Source.AUTH, List.of(future)))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("时间");
        assertThat(count("lx_sys_audit_event")).isEqualTo(1L);
    }

    @Test
    @DisplayName("查询作用域：企业租户隔离并禁止越权 tenantId；平台视图可按租户筛选并查看无租户登录失败")
    void queryShouldEnforceTenantScopeAndFilters() {
        AuditEvent eventA = bffEvent(TENANT_A, "bff:login");
        AuditEvent eventB = bffEvent(TENANT_B, "bff:login");
        AuditEvent noTenant = new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.AUTH, null,
            AuditEvent.Kind.UNKNOWN, null, null, "auth:credential", "USER", null,
            AuditEvent.Outcome.FAILURE, Instant.now(), null, Map.of("reasonCode", "INVALID_CREDENTIALS"));
        auditService.ingest(AuditEvent.Source.BFF, List.of(eventA));
        auditService.ingest(AuditEvent.Source.BFF, List.of(eventB));
        auditService.ingest(AuditEvent.Source.AUTH, List.of(noTenant));

        AuditPageQuery allForA = new AuditPageQuery();
        allForA.setOperation("bff:login");
        allForA.setSource("BFF");
        allForA.setOutcome("SUCCESS");
        var pageA = inTenant(A, () -> auditService.page(allForA));
        assertThat(pageA.total()).isEqualTo(1L);
        assertThat(pageA.records().get(0).eventId()).isEqualTo(eventA.eventId());

        AuditPageQuery cross = new AuditPageQuery();
        cross.setTenantId(TENANT_B);
        assertThatThrownBy(() -> inTenant(A, () -> auditService.page(cross)))
            .isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.CROSS_TENANT_DENIED.getCode());
        assertThatThrownBy(() -> inTenant(A, () -> auditService.detail(eventB.eventId())))
            .isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.NOT_FOUND.getCode());

        AuditPageQuery platformAll = new AuditPageQuery();
        assertThat(inTenant(PLATFORM, () -> auditService.page(platformAll)).total()).isEqualTo(3L);
        AuditPageQuery platformFiltered = new AuditPageQuery();
        platformFiltered.setTenantId(TENANT_B);
        var platformPage = inTenant(PLATFORM, () -> auditService.page(platformFiltered));
        assertThat(platformPage.total()).isEqualTo(1L);
        assertThat(platformPage.records().get(0).eventId()).isEqualTo(eventB.eventId());
        assertThat(inTenant(PLATFORM, () -> auditService.detail(noTenant.eventId())).tenantId()).isNull();

        AuditPageQuery range = new AuditPageQuery();
        range.setFrom(Instant.now().plus(1, ChronoUnit.HOURS));
        assertThat(inTenant(PLATFORM, () -> auditService.page(range)).total()).isZero();
        AuditPageQuery invalidRange = new AuditPageQuery();
        invalidRange.setFrom(Instant.now());
        invalidRange.setTo(Instant.now().minus(1, ChronoUnit.HOURS));
        assertThatThrownBy(() -> inTenant(PLATFORM, () -> auditService.page(invalidRange)))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("筛选条件无效");
        assertThatThrownBy(() -> inTenant(PLATFORM, () -> auditService.detail("not-a-uuid")))
            .isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.PARAM_INVALID.getCode());
        assertThatThrownBy(() -> inTenant(PLATFORM, () -> auditService.detail(UUID.randomUUID().toString())))
            .isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.NOT_FOUND.getCode());
    }

    @Test
    @DisplayName("导出：普通 CSV 受保护且限当前租户；超过 1000 条拒绝导出")
    void exportShouldProtectCsvAndEnforceLimit() {
        AuditEvent eventA = bffEvent(TENANT_A, "bff:login");
        AuditEvent eventB = bffEvent(TENANT_B, "bff:login");
        auditService.ingest(AuditEvent.Source.BFF, List.of(eventA));
        auditService.ingest(AuditEvent.Source.BFF, List.of(eventB));

        AuditPageQuery query = new AuditPageQuery();
        byte[] csv = inTenant(A, () -> auditService.export(query));
        String text = new String(csv, StandardCharsets.UTF_8);
        assertThat(text).contains(eventA.eventId()).doesNotContain(eventB.eventId());
        assertThat(text).contains("eventId", "operation", "outcome");
        List<String> exports = outboxJson();
        assertThat(exports).hasSize(1);
        AuditEvent exportEvent = AuditJson.decode(exports.get(0));
        assertThat(exportEvent.operation()).isEqualTo("system:audit:export");
        assertThat(exportEvent.targetType()).isEqualTo("AUDIT_EXPORT");
        assertThat(exportEvent.outcome()).isEqualTo(AuditEvent.Outcome.SUCCESS);

        insertEventsDirectly(1001);
        assertThatThrownBy(() -> inTenant(PLATFORM, () -> auditService.export(new AuditPageQuery())))
            .isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
    }

    @Test
    @DisplayName("保留期清理只删事件正文，保留去重凭证；旧事件重投只确认不复活历史")
    void retentionShouldKeepReceiptAndPreventReplayResurrection() {
        AuditEvent event = authEvent(TENANT_A, "auth:credential", "SUCCESS");
        auditService.ingest(AuditEvent.Source.AUTH, List.of(event));
        jdbcTemplate.update("update lx_sys_audit_event set received_at = ?",
            Timestamp.from(Instant.now().minus(100, ChronoUnit.DAYS)));

        assertThat(auditService.purgeExpired()).isEqualTo(1);
        assertThat(count("lx_sys_audit_event")).isZero();
        assertThat(count("lx_sys_audit_receipt")).isEqualTo(1L);

        assertThat(auditService.ingest(AuditEvent.Source.AUTH, List.of(event)))
            .containsExactly(event.eventId());
        assertThat(count("lx_sys_audit_event")).isZero();
        assertThat(count("lx_sys_audit_receipt")).isEqualTo(1L);
    }

    @Test
    void malformedAndConflictingLocalRowsAreIsolatedWithoutLosingTheBatch() {
        var valid = systemEvent(TENANT_A, "system:user:update", AuditEvent.Outcome.SUCCESS, "55", Map.of());
        var conflict = systemEvent(TENANT_A, "system:user:update", AuditEvent.Outcome.SUCCESS, "66", Map.of());
        var malformed = UUID.randomUUID();
        jdbcTemplate.update("""
            insert into lx_sys_audit_outbox(event_id, tenant_id, event_json, occurred_at)
            values (?, ?, '{"source":"SYSTEM"}'::jsonb, now())
            """, malformed, TENANT_A);
        jdbcTemplate.update("""
            insert into lx_sys_audit_receipt(event_id, tenant_id, source, digest)
            values (?, ?, 'SYSTEM', ?)
            """, UUID.fromString(conflict.eventId()), TENANT_A, AuditJson.hash("different"));
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            auditGateway.appendOutbox(conflict);
            auditGateway.appendOutbox(valid);
        });

        assertThat(auditService.collect()).isOne();

        assertThat(auditService.collect()).isZero();
        assertThat(count("lx_sys_audit_receipt")).isEqualTo(2);
        assertThat(count("lx_sys_audit_event")).isOne();
        assertThat(inTenant(A, () -> auditService.detail(valid.eventId())).eventId()).isEqualTo(valid.eventId());
        assertThat(auditService.backlog()).isEqualTo(new AuditGateway.Backlog(0, 2));
        assertThat(jdbcTemplate.queryForList("""
            select failure_code from lx_sys_audit_outbox where dead_at is not null
            """, String.class)).containsExactlyInAnyOrder("INVALID", "CONFLICT");
    }

    @Test
    void concurrentRedeliveryAndCollectorsProduceOneReceiptAndBodyPerEvent() throws Exception {
        var inbound = java.util.stream.IntStream.range(0, 50)
            .mapToObj(index -> authEvent(TENANT_A, "auth:login", "SUCCESS"))
            .toList();
        var local = java.util.stream.IntStream.range(0, 75)
            .mapToObj(index -> systemEvent(TENANT_B, "system:user:update", AuditEvent.Outcome.SUCCESS, "5", Map.of()))
            .toList();
        new TransactionTemplate(transactions).executeWithoutResult(status -> local.forEach(auditGateway::appendOutbox));

        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var first = executor.submit(() -> auditService.ingest(AuditEvent.Source.AUTH, inbound));
            var other = executor.submit(() -> auditService.ingest(AuditEvent.Source.AUTH, inbound.reversed()));
            var collector = executor.submit(auditService::collect);
            var replica = executor.submit(auditService::collect);

            assertThat(first.get()).hasSize(50);
            assertThat(other.get()).hasSize(50);
            assertThat(collector.get() + replica.get()).isEqualTo(75);
        }
        assertThat(count("lx_sys_audit_outbox")).isZero();
        assertThat(count("lx_sys_audit_receipt")).isEqualTo(125);
        assertThat(count("lx_sys_audit_event")).isEqualTo(125);
    }

    @Test
    void failedBodyWriteLeavesReceiptsAndOutboxRetryable() {
        var local = systemEvent(TENANT_A, "system:user:create", AuditEvent.Outcome.SUCCESS, "98", Map.of());
        var inbound = authEvent(TENANT_A, "auth:login", "SUCCESS");
        new TransactionTemplate(transactions).executeWithoutResult(status -> auditGateway.appendOutbox(local));
        jdbcTemplate.execute("""
            alter table lx_sys_audit_event add constraint check_simulated_failure check (tenant_id <> 9201)
            """);
        try {
            assertThatThrownBy(auditService::collect).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThatThrownBy(() -> auditService.ingest(AuditEvent.Source.AUTH, List.of(inbound)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);

            assertThat(count("lx_sys_audit_receipt")).isZero();
            assertThat(count("lx_sys_audit_event")).isZero();
            assertThat(count("lx_sys_audit_outbox")).isOne();
        } finally {
            jdbcTemplate.execute("alter table lx_sys_audit_event drop constraint check_simulated_failure");
        }

        assertThat(auditService.collect()).isOne();
        auditService.ingest(AuditEvent.Source.AUTH, List.of(inbound));
        assertThat(count("lx_sys_audit_event")).isEqualTo(2);
    }

    @Test
    void cursorOrdersTiesAndDoesNotRepeatRowsAfterNewerArrivals() {
        var events = java.util.stream.IntStream.range(0, 5)
            .mapToObj(index -> bffEvent(TENANT_A, "bff:login"))
            .toList();
        var outside = bffEvent(TENANT_B, "bff:login");
        auditService.ingest(AuditEvent.Source.BFF, events);
        auditService.ingest(AuditEvent.Source.BFF, List.of(outside));
        jdbcTemplate.update("update lx_sys_audit_event set occurred_at = now() - interval '1 hour'");
        var expected = events.stream()
            .map(AuditEvent::eventId)
            .sorted(java.util.Comparator.reverseOrder())
            .toList();

        var query = new AuditPageQuery();
        query.setPageSize(2);
        var first = inTenant(A, () -> auditService.window(query));
        assertThat(first.records()).extracting("eventId").containsExactlyElementsOf(expected.subList(0, 2));
        assertThat(first.nextCursor()).isEqualTo(expected.get(1));
        auditService.ingest(AuditEvent.Source.BFF, List.of(bffEvent(TENANT_A, "bff:refresh")));

        query.setCursor(first.nextCursor());
        var next = inTenant(A, () -> auditService.window(query));
        assertThat(next.records()).extracting("eventId").containsExactlyElementsOf(expected.subList(2, 4));
        query.setCursor(next.nextCursor());
        var last = inTenant(A, () -> auditService.window(query));
        assertThat(last.records()).extracting("eventId").containsExactly(expected.getLast());
        assertThat(last.nextCursor()).isNull();

        query.setCursor(first.nextCursor());
        query.setOperation("bff:refresh");
        assertThatThrownBy(() -> inTenant(A, () -> auditService.window(query))).hasMessageContaining("游标");
        query.setOperation(null);
        for (String invalid : List.of("bad", "1-2-3-4-5", outside.eventId(), UUID.randomUUID().toString())) {
            query.setCursor(invalid);
            assertThatThrownBy(() -> inTenant(A, () -> auditService.window(query))).hasMessageContaining("游标");
        }
        query.setTenantId(TENANT_B);
        assertThatThrownBy(() -> inTenant(A, () -> auditService.window(query)))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("越过");
    }

    @Test
    void sameEventTwiceInOneBatchIsIdempotentAndCsvSpansMoreThanOneWindow() {
        var event = authEvent(TENANT_A, "auth:login", "SUCCESS");
        var ids = auditService.ingest(AuditEvent.Source.AUTH, List.of(event, event));
        assertThat(ids).containsExactly(event.eventId(), event.eventId());
        assertThat(count("lx_sys_audit_event")).isOne();

        insertEventsDirectly(999);
        var result = inTenant(PLATFORM, () -> auditService.export(new AuditPageQuery()));

        var lines = new String(result, StandardCharsets.UTF_8).lines().toList();
        assertThat(lines).hasSize(1001).doesNotHaveDuplicates();
    }

    @Test
    void concurrentRetentionSkipsLockedRowsAndLeavesReceipts() {
        var one = bffEvent(TENANT_A, "bff:login");
        var two = bffEvent(TENANT_B, "bff:logout");
        auditService.ingest(AuditEvent.Source.BFF, List.of(one, two));
        jdbcTemplate.update("update lx_sys_audit_event set received_at = now() - interval '100 days'");
        var replica = new TransactionTemplate(transactions);
        replica.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbcTemplate.queryForObject("""
                select event_id from lx_sys_audit_event where event_id = ? for update
                """, UUID.class, UUID.fromString(one.eventId()));
            Integer removed = replica.execute(other -> {
                jdbcTemplate.execute("set local lock_timeout = '1s'");
                return auditService.purgeExpired();
            });
            assertThat(removed).isOne();
        });

        assertThat(auditService.purgeExpired()).isOne();
        assertThat(count("lx_sys_audit_event")).isZero();
        assertThat(count("lx_sys_audit_receipt")).isEqualTo(2);
    }

    private void insertEventsDirectly(int count) {
        List<Object[]> rows = new ArrayList<>();
        Instant now = Instant.now();
        for (int index = 0; index < count; index++) {
            AuditEvent event = new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.AUTH, 1L,
                AuditEvent.Kind.UNKNOWN, null, null, "auth:credential", "USER", null,
                AuditEvent.Outcome.SUCCESS, now, null, Map.of("reasonCode", "SUCCESS"));
            rows.add(new Object[]{UUID.fromString(event.eventId()), event.tenantId(), event.source().name(),
                event.operation(), event.outcome().name(), AuditJson.encode(event),
                Timestamp.from(event.occurredAt())});
        }
        jdbcTemplate.batchUpdate("insert into lx_sys_audit_event(event_id,tenant_id,source,operation,outcome,event_json,occurred_at) "
            + "values(?,?,?,?,?,cast(? as jsonb),?)", rows);
    }

    private long count(String table) {
        Long value = jdbcTemplate.queryForObject("select count(*) from " + table, Long.class);
        return value == null ? 0 : value;
    }

    private List<String> outboxJson() {
        return jdbcTemplate.queryForList(
            "select event_json::text from lx_sys_audit_outbox order by created_at,event_id", String.class);
    }

    private void ensureTenant(long id, String code) {
        jdbcTemplate.update("insert into lx_sys_tenant(id,tenant_code,tenant_name,tenant_type) "
                + "values(?,?,?,'ENTERPRISE') on conflict (id) do update set tenant_code=excluded.tenant_code",
            id, code, code);
    }

    private <T> T as(LxTenant tenant, String actorId, Supplier<T> action) {
        Jwt jwt = jwt(actorId);
        SecurityContextHolder.getContext().setAuthentication(
            new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("system:user:create"))));
        try {
            return TenantContextHolder.callWith(tenant, action);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private <T> T inTenant(LxTenant tenant, Supplier<T> action) {
        return TenantContextHolder.callWith(tenant, action);
    }
}
