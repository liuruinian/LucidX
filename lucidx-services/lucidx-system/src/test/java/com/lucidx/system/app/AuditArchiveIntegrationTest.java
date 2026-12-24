package com.lucidx.system.app;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.AuditArchiveService;
import com.lucidx.system.app.service.AuditService;
import com.lucidx.system.app.vo.AuditArchiveVerificationVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("防篡改审计归档（真实 PG）")
class AuditArchiveIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final long TENANT_A = 9401L;

	private static final long TENANT_B = 9402L;

	private static final LxTenant CONTEXT_A = LxTenant.of(TENANT_A, "archive-a", IsolationMode.ROW, 0L);

	private static final LxTenant CONTEXT_B = LxTenant.of(TENANT_B, "archive-b", IsolationMode.ROW, 0L);

	private static final LxTenant PLATFORM = LxTenant.platformWide(1L, "platform", 0L);

	private final AuditService auditService;

	private final AuditArchiveService archiveService;

	@Autowired
	AuditArchiveIntegrationTest(JdbcTemplate jdbcTemplate, AuditService auditService,
			AuditArchiveService archiveService) {
		super(jdbcTemplate);
		this.auditService = auditService;
		this.archiveService = archiveService;
	}

	@BeforeEach
	void resetData() {
		this.jdbcTemplate.execute("truncate table lx_sys_audit_archive_entry, lx_sys_audit_outbox, "
			+ "lx_sys_audit_receipt, lx_sys_audit_event");
		this.jdbcTemplate.update("delete from lx_sys_tenant where id in (?, ?)", TENANT_A, TENANT_B);
		this.jdbcTemplate.update("insert into lx_sys_tenant(id, tenant_code, tenant_name) "
			+ "values (9401, 'archive-a', '租户A')");
		this.jdbcTemplate.update("insert into lx_sys_tenant(id, tenant_code, tenant_name) "
			+ "values (9402, 'archive-b', '租户B')");
	}

	@Test
	@DisplayName("汇聚事件按租户生成连续哈希链，重复投递不产生重复归档")
	void aggregatedEventsShouldFormPerTenantHashChains() {
		Instant base = Instant.parse("2026-12-24T00:00:00Z");
		AuditEvent first = bffEvent(TENANT_A, "bff:login", base);
		AuditEvent second = bffEvent(TENANT_A, "bff:refresh", base.plusSeconds(1));
		AuditEvent other = bffEvent(TENANT_B, "bff:login", base.plusSeconds(2));
		this.auditService.ingest(AuditEvent.Source.BFF, List.of(first, second, other));
		this.auditService.ingest(AuditEvent.Source.BFF, List.of(first));

		assertThat(archiveCount("tenant:" + TENANT_A)).isEqualTo(2);
		assertThat(archiveCount("tenant:" + TENANT_B)).isOne();
		assertThat(sequence("tenant:" + TENANT_A, first.eventId())).isOne();
		assertThat(sequence("tenant:" + TENANT_A, second.eventId())).isEqualTo(2);
		String genesis = "0".repeat(64);
		assertThat(previousHash("tenant:" + TENANT_A, 1)).isEqualTo(genesis);
		assertThat(previousHash("tenant:" + TENANT_A, 2))
			.isEqualTo(entryHash("tenant:" + TENANT_A, 1));
		assertThat(entryHash("tenant:" + TENANT_A, 1)).isEqualTo(expectedHash(genesis, 1,
			eventJson("tenant:" + TENANT_A, 1)));
		AuditArchiveVerificationVO verification = TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(null, 1, 2));
		assertThat(verification.valid()).isTrue();
		assertThat(verification.checked()).isEqualTo(2);
	}

	@Test
	@DisplayName("修改归档正文会破坏哈希校验")
	void verificationShouldDetectModifiedEventJson() {
		AuditEvent event = bffEvent(TENANT_A, "bff:login");
		this.auditService.ingest(AuditEvent.Source.BFF, List.of(event));
		this.jdbcTemplate.update("update lx_sys_audit_archive_entry set event_json = ? where event_id = ?",
			AuditJson.encode(bffEvent(TENANT_A, "bff:tampered")), UUID.fromString(event.eventId()));

		AuditArchiveVerificationVO verification = TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(null, 1, 1));

		assertThat(verification.valid()).isFalse();
		assertThat(verification.reasonCode()).isEqualTo("ENTRY_HASH_MISMATCH");
	}

	@Test
	@DisplayName("修改前序哈希、制造序列缺口或错误创世锚点均会失败")
	void verificationShouldDetectBrokenLinksAndGaps() {
		this.auditService.ingest(AuditEvent.Source.BFF,
			List.of(bffEvent(TENANT_A, "bff:one"), bffEvent(TENANT_A, "bff:two")));
		this.jdbcTemplate.update("update lx_sys_audit_archive_entry set previous_hash = ? where chain_id = ? "
			+ "and sequence = 2", "1".repeat(64), "tenant:" + TENANT_A);
		assertThat(TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(null, 1, 2)).valid()).isFalse();

		this.jdbcTemplate.update("update lx_sys_audit_archive_entry set sequence = 3 where chain_id = ? "
			+ "and sequence = 2", "tenant:" + TENANT_A);
		assertThat(TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(null, 1, 2)).valid()).isFalse();

		this.jdbcTemplate.update("update lx_sys_audit_archive_entry set previous_hash = ? where chain_id = ? "
			+ "and sequence = 1", "2".repeat(64), "tenant:" + TENANT_A);
		assertThat(TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(null, 1, 1)).valid()).isFalse();
	}

	@Test
	@DisplayName("归档身份列与哈希正文不一致时拒绝验证")
	void verificationShouldDetectIdentityColumnTampering() {
		AuditEvent event = bffEvent(TENANT_A, "bff:identity");
		this.auditService.ingest(AuditEvent.Source.BFF, List.of(event));
		this.jdbcTemplate.update("update lx_sys_audit_archive_entry set event_id = ? where chain_id = ?",
			UUID.randomUUID(), "tenant:" + TENANT_A);

		AuditArchiveVerificationVO eventMismatch = TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(null, 1, 1));
		assertThat(eventMismatch.valid()).isFalse();
		assertThat(eventMismatch.reasonCode()).isEqualTo("EVENT_ID_MISMATCH");

		this.jdbcTemplate.update("update lx_sys_audit_archive_entry set event_id = ?, tenant_id = ? "
			+ "where chain_id = ?", UUID.fromString(event.eventId()), TENANT_B, "tenant:" + TENANT_A);
		AuditArchiveVerificationVO tenantMismatch = TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(null, 1, 1));
		assertThat(tenantMismatch.valid()).isFalse();
		assertThat(tenantMismatch.reasonCode()).isEqualTo("TENANT_ID_MISMATCH");
	}

	@Test
	@DisplayName("区间验证会校验锚点正文，而不是直接信任锚点摘要")
	void rangeVerificationShouldValidateAnchorBody() {
		this.auditService.ingest(AuditEvent.Source.BFF,
			List.of(bffEvent(TENANT_A, "bff:anchor-one"), bffEvent(TENANT_A, "bff:anchor-two")));
		this.jdbcTemplate.update("update lx_sys_audit_archive_entry set event_json = ? where chain_id = ? "
			+ "and sequence = 1", AuditJson.encode(bffEvent(TENANT_A, "bff:anchor-tampered")),
			"tenant:" + TENANT_A);

		AuditArchiveVerificationVO verification = TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(null, 2, 2));

		assertThat(verification.valid()).isFalse();
		assertThat(verification.reasonCode()).isEqualTo("ANCHOR_HASH_MISMATCH");
	}

	@Test
	@DisplayName("租户不能验证或导出其他租户链，平台可显式选择租户")
	void verificationAndExportShouldEnforceTenantScope() {
		AuditEvent event = bffEvent(TENANT_B, "bff:login");
		this.auditService.ingest(AuditEvent.Source.BFF, List.of(event));

		assertThatThrownBy(() -> TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(TENANT_B, 1, 1)))
			.isInstanceOf(ServiceException.class)
			.extracting(error -> ((ServiceException) error).getCode())
			.isEqualTo(ErrorCode.CROSS_TENANT_DENIED.getCode());
		byte[] exported = TenantContextHolder.callWith(PLATFORM,
			() -> this.archiveService.exportChain(TENANT_B, 1, 1));
		String csv = new String(exported, StandardCharsets.UTF_8);
		assertThat(csv).contains(event.eventId()).contains("previousHash").contains("entryHash")
			.contains("eventJson");
	}

	@Test
	@DisplayName("历史事件可按批次回填到归档链")
	void archivePendingShouldBackfillHistoricalEvents() {
		AuditEvent historical = bffEvent(TENANT_A, "bff:historical");
		this.jdbcTemplate.update("""
			insert into lx_sys_audit_event(event_id, tenant_id, source, operation, outcome, event_json, occurred_at)
			values (?, ?, 'BFF', 'bff:historical', 'SUCCESS', cast(? as jsonb), ?)
			""", UUID.fromString(historical.eventId()), TENANT_A, AuditJson.encode(historical),
			java.sql.Timestamp.from(historical.occurredAt()));

		int archived = this.archiveService.archivePending(10);

		assertThat(archived).isOne();
		assertThat(archiveCount("tenant:" + TENANT_A)).isOne();
		assertThat(TenantContextHolder.callWith(CONTEXT_A,
			() -> this.archiveService.verifyChain(null, 1, 1)).valid()).isTrue();
	}

	private long archiveCount(String chainId) {
		return this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_audit_archive_entry where chain_id = ?", Long.class, chainId);
	}

	private long sequence(String chainId, String eventId) {
		return this.jdbcTemplate.queryForObject(
			"select sequence from lx_sys_audit_archive_entry where chain_id = ? and event_id = ?",
			Long.class, chainId, UUID.fromString(eventId));
	}

	private String previousHash(String chainId, long sequence) {
		return this.jdbcTemplate.queryForObject(
			"select previous_hash from lx_sys_audit_archive_entry where chain_id = ? and sequence = ?",
			String.class, chainId, sequence);
	}

	private String entryHash(String chainId, long sequence) {
		return this.jdbcTemplate.queryForObject(
			"select entry_hash from lx_sys_audit_archive_entry where chain_id = ? and sequence = ?",
			String.class, chainId, sequence);
	}

	private String eventJson(String chainId, long sequence) {
		return this.jdbcTemplate.queryForObject(
			"select event_json from lx_sys_audit_archive_entry where chain_id = ? and sequence = ?",
			String.class, chainId, sequence);
	}

	private static String expectedHash(String previousHash, long sequence, String eventJson) {
		return AuditJson.hash(previousHash + "\n" + sequence + "\n" + eventJson);
	}

	private static AuditEvent bffEvent(long tenantId, String operation) {
		return bffEvent(tenantId, operation, Instant.now());
	}

	private static AuditEvent bffEvent(long tenantId, String operation, Instant occurredAt) {
		return new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.BFF, tenantId,
			AuditEvent.Kind.UNKNOWN, null, null, operation, "USER", null, AuditEvent.Outcome.SUCCESS,
			occurredAt, null, Map.of("archivePolicy", "HASH_CHAIN"));
	}
}
