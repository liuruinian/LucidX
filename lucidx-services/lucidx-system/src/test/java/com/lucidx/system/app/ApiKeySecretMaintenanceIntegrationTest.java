package com.lucidx.system.app;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.Map;

import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.ApiKeySecretMaintenanceService;
import com.lucidx.system.app.service.support.ApiKeySecretCipher;
import com.lucidx.system.app.vo.ApiKeySecretMaintenanceVO;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.ApiKeySecretRevisionGateway;
import com.lucidx.system.support.ApisixAdminStub;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("API-Key 主密钥维护（真实 PG + APISIX Stub）")
class ApiKeySecretMaintenanceIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final LxTenant TENANT_A = LxTenant.of(9301L, "secret-a", IsolationMode.ROW, 0L);

	private static final LxTenant TENANT_B = LxTenant.of(9302L, "secret-b", IsolationMode.ROW, 0L);

	private static final String OLD_KEY = temporaryKey();

	private static final String NEW_KEY = temporaryKey();

	private static final ApisixAdminStub APISIX = ApisixAdminStub.start();

	private final ApiKeySecretMaintenanceService maintenance;

	private final ApiKeyBindGateway bindGateway;

	private final ApiKeySecretRevisionGateway revisionGateway;

	private final ApiKeySecretCipher cipher;

	@DynamicPropertySource
	static void apikeyProperties(DynamicPropertyRegistry registry) {
		registry.add("lucidx.apikey.apisix-admin-url", APISIX::url);
		registry.add("lucidx.apikey.apisix-admin-key", () -> "test-admin-key");
		registry.add("lucidx.apikey.master-key", () -> NEW_KEY);
		registry.add("lucidx.apikey.current-key-id", () -> "key-new");
		registry.add("lucidx.apikey.previous-keys.v1", () -> OLD_KEY);
		registry.add("lucidx.apikey.previous-keys.key-old", () -> OLD_KEY);
		registry.add("lucidx.apikey.versioned-envelope-enabled", () -> "true");
		registry.add("lucidx.apikey.reconcile-enabled", () -> "false");
	}

	@AfterAll
	static void stopStub() {
		APISIX.close();
	}

	@BeforeEach
	void resetData() {
		this.jdbcTemplate.execute("truncate table lx_sys_apikey_secret_revision, lx_sys_audit_outbox, "
			+ "lx_sys_audit_receipt, lx_sys_audit_event, apisix_ak_custom_routes, apisix_ak_custom_binds");
		this.jdbcTemplate.update("delete from lx_sys_tenant where id in (?, ?)", 9301L, 9302L);
		this.jdbcTemplate.update("insert into lx_sys_tenant(id, tenant_code, tenant_name) "
			+ "values (9301, 'secret-a', '租户A')");
		this.jdbcTemplate.update("insert into lx_sys_tenant(id, tenant_code, tenant_name) "
			+ "values (9302, 'secret-b', '租户B')");
		APISIX.clear();
	}

	@Autowired
	ApiKeySecretMaintenanceIntegrationTest(JdbcTemplate jdbcTemplate,
			ApiKeySecretMaintenanceService maintenance, ApiKeyBindGateway bindGateway,
			ApiKeySecretRevisionGateway revisionGateway, ApiKeySecretCipher cipher) {
		super(jdbcTemplate);
		this.maintenance = maintenance;
		this.bindGateway = bindGateway;
		this.revisionGateway = revisionGateway;
		this.cipher = cipher;
	}

	@Test
	@DisplayName("重加密保存修订历史与审计，不调用 APISIX")
	void reencryptShouldPersistHistoryAndAuditWithoutGatewayCalls() {
		String plaintext = "sk_legacy_secret";
		String legacy = new ApiKeySecretCipher(OLD_KEY).encrypt(plaintext);
		long id = insertBinding(TENANT_A.tenantId(), "LEGACY", legacy);

		ApiKeySecretMaintenanceVO result = TenantContextHolder.callWith(TENANT_A,
			() -> this.maintenance.reencryptBatch(10));

		assertThat(result.scanned()).isOne();
		assertThat(result.updated()).isOne();
		assertThat(result.deferred()).isZero();
		assertThat(result.failed()).isZero();
		String upgraded = secretCipher(id);
		assertThat(upgraded).startsWith("AK:v2:key-new:");
		assertThat(this.cipher.decrypt(upgraded)).isEqualTo(plaintext);
		assertThat(this.jdbcTemplate.queryForObject(
			"select old_cipher from lx_sys_apikey_secret_revision where bind_id = ?", String.class, id))
			.isEqualTo(legacy);
		assertThat(this.jdbcTemplate.queryForObject(
			"select new_cipher from lx_sys_apikey_secret_revision where bind_id = ?", String.class, id))
			.isEqualTo(upgraded);
		assertThat(this.jdbcTemplate.queryForList(
			"select event_json->>'operation' from lx_sys_audit_outbox", String.class))
			.contains("system:apikey:secret:reencrypt");
		assertThat(APISIX.requests()).isEmpty();
	}

	@Test
	@DisplayName("活跃同步租约只延期重加密，租约字段原样保留")
	void activeLeaseShouldDeferReencryptionWithoutChangingLease() {
		String legacy = new ApiKeySecretCipher(OLD_KEY).encrypt("sk_leased");
		long id = insertBinding(TENANT_A.tenantId(), "LEASED", legacy);
		String owner = "00000000-0000-0000-0000-000000000001";
		this.jdbcTemplate.update("""
			update apisix_ak_custom_binds
				set sync_owner = ?, sync_until = statement_timestamp() + interval '1 minute',
					sync_action = 'CREDENTIAL', sync_status = 'PENDING', last_sync_at = null
				where id = ?
			""", owner, id);

		ApiKeySecretMaintenanceVO result = TenantContextHolder.callWith(TENANT_A,
			() -> this.maintenance.reencryptBatch(10));

		assertThat(result.scanned()).isOne();
		assertThat(result.updated()).isZero();
		assertThat(result.deferred()).isOne();
		assertThat(secretCipher(id)).isEqualTo(legacy);
		assertThat(this.jdbcTemplate.queryForObject(
			"select sync_owner from apisix_ak_custom_binds where id = ?", String.class, id))
			.isEqualTo(owner);
		assertThat(this.jdbcTemplate.queryForObject(
			"select sync_action from apisix_ak_custom_binds where id = ?", String.class, id))
			.isEqualTo("CREDENTIAL");
		assertThat(this.jdbcTemplate.queryForObject(
			"select sync_status from apisix_ak_custom_binds where id = ?", String.class, id))
			.isEqualTo("PENDING");
		assertThat(this.jdbcTemplate.queryForObject(
			"select sync_until from apisix_ak_custom_binds where id = ?", Timestamp.class, id))
			.isAfter(new Timestamp(System.currentTimeMillis()));
		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_apikey_secret_revision where bind_id = ?", Long.class, id))
			.isZero();
		assertThat(APISIX.requests()).isEmpty();
	}

	@Test
	@DisplayName("回退恢复旧密文并记录回退审计")
	void rollbackShouldRestorePreviousCipherAndAudit() {
		String legacy = new ApiKeySecretCipher(OLD_KEY).encrypt("sk_rollback");
		long id = insertBinding(TENANT_A.tenantId(), "ROLLBACK", legacy);
		TenantContextHolder.runWith(TENANT_A, () -> this.maintenance.reencryptBatch(10));

		ApiKeySecretMaintenanceVO result = TenantContextHolder.callWith(TENANT_A,
			() -> this.maintenance.rollbackBatch(10));

		assertThat(result.rolledBack()).isOne();
		assertThat(secretCipher(id)).isEqualTo(legacy);
		assertThat(this.cipher.decrypt(secretCipher(id))).isEqualTo("sk_rollback");
		assertThat(this.jdbcTemplate.queryForObject(
			"select rolled_back_at is not null from lx_sys_apikey_secret_revision where bind_id = ?",
			Boolean.class, id)).isTrue();
		assertThat(this.jdbcTemplate.queryForList(
			"select event_json->>'operation' from lx_sys_audit_outbox", String.class))
			.contains("system:apikey:secret:rollback");
		assertThat(APISIX.requests()).isEmpty();
	}

	@Test
	@DisplayName("校验区分可解密与损坏密文且不记录密文")
	void verifyShouldReportValidAndInvalidCiphertexts() {
		long valid = insertBinding(TENANT_A.tenantId(), "VALID",
			new ApiKeySecretCipher(OLD_KEY).encrypt("sk_valid"));
		long invalid = insertBinding(TENANT_A.tenantId(), "INVALID", "AK:v2:key-new:not-base64");

		ApiKeySecretMaintenanceVO result = TenantContextHolder.callWith(TENANT_A,
			() -> this.maintenance.verifyBatch(10));

		assertThat(result.scanned()).isEqualTo(2);
		assertThat(result.verified()).isOne();
		assertThat(result.invalid()).isOne();
		assertThat(secretCipher(valid)).startsWith("AK:v1:");
		assertThat(secretCipher(invalid)).isEqualTo("AK:v2:key-new:not-base64");
		assertThat(APISIX.requests()).isEmpty();
	}

	@Test
	@DisplayName("租户维护不能重加密其他租户")
	void reencryptShouldRemainTenantScoped() {
		long first = insertBinding(TENANT_A.tenantId(), "TENANT-A",
			new ApiKeySecretCipher(OLD_KEY).encrypt("sk_a"));
		long second = insertBinding(TENANT_B.tenantId(), "TENANT-B",
			new ApiKeySecretCipher(OLD_KEY).encrypt("sk_b"));

		ApiKeySecretMaintenanceVO result = TenantContextHolder.callWith(TENANT_A,
			() -> this.maintenance.reencryptBatch(10));

		assertThat(result.updated()).isOne();
		assertThat(secretCipher(first)).startsWith("AK:v2:key-new:");
		assertThat(secretCipher(second)).startsWith("AK:v1:");
	}

	@Test
	@DisplayName("条件更新拒绝过期版本和被替换的密文")
	void conditionalSecretUpdateShouldRejectStaleWrites() {
		String legacy = new ApiKeySecretCipher(OLD_KEY).encrypt("sk_conditional");
		long id = insertBinding(TENANT_A.tenantId(), "CONDITIONAL", legacy);
		String upgraded = this.cipher.reencrypt(legacy);

		TenantContextHolder.runWith(TENANT_A, () -> {
			assertThat(this.bindGateway.updateSecretCipher(id, 99L, legacy, upgraded)).isFalse();
			assertThat(this.bindGateway.updateSecretCipher(id, 0L, "AK:v1:other", upgraded)).isFalse();
		});
		assertThat(secretCipher(id)).isEqualTo(legacy);
	}

	@Test
	@DisplayName("调用方游标跨批推进，不会重复扫描首批记录")
	void cursorShouldAdvanceAcrossBatches() {
		long first = insertBinding(TENANT_A.tenantId(), "CURSOR-1",
			new ApiKeySecretCipher(OLD_KEY).encrypt("sk_cursor_1"));
		long second = insertBinding(TENANT_A.tenantId(), "CURSOR-2",
			new ApiKeySecretCipher(OLD_KEY).encrypt("sk_cursor_2"));
		long third = insertBinding(TENANT_A.tenantId(), "CURSOR-3",
			new ApiKeySecretCipher(OLD_KEY).encrypt("sk_cursor_3"));
		long middle = Math.max(first, Math.min(second, third));
		long last = Math.max(Math.max(first, second), third);
		long lowest = Math.min(Math.min(first, second), third);

		ApiKeySecretMaintenanceVO firstBatch = TenantContextHolder.callWith(TENANT_A,
			() -> this.maintenance.reencryptBatch(2, 0));
		ApiKeySecretMaintenanceVO secondBatch = TenantContextHolder.callWith(TENANT_A,
			() -> this.maintenance.reencryptBatch(2, firstBatch.nextAfterId()));

		assertThat(firstBatch.scanned()).isEqualTo(2);
		assertThat(firstBatch.nextAfterId()).isEqualTo(middle);
		assertThat(secondBatch.scanned()).isEqualTo(1);
		assertThat(secondBatch.nextAfterId()).isEqualTo(last);
		assertThat(secretCipher(lowest)).startsWith("AK:v2:key-new:");
		assertThat(secretCipher(middle)).startsWith("AK:v2:key-new:");
		assertThat(secretCipher(last)).startsWith("AK:v2:key-new:");
		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from apisix_ak_custom_binds where secret_key like 'AK:v2:%'", Long.class))
			.isEqualTo(3);
	}

	@Test
	@DisplayName("连续轮换保留多个活跃修订，不要求中间回退")
	void consecutiveRotationsShouldPreserveActiveHistory() {
		String legacy = new ApiKeySecretCipher(OLD_KEY).encrypt("sk_consecutive");
		String previous = new ApiKeySecretCipher("key-old", OLD_KEY, Map.of(), true)
			.encrypt("sk_consecutive");
		long id = insertBinding(TENANT_A.tenantId(), "CONSECUTIVE", previous);
		this.revisionGateway.insert(id, TENANT_A.tenantId(), legacy, previous, "test");

		ApiKeySecretMaintenanceVO result = TenantContextHolder.callWith(TENANT_A,
			() -> this.maintenance.reencryptBatch(10, 0));

		assertThat(result.updated()).isOne();
		assertThat(secretCipher(id)).startsWith("AK:v2:key-new:");
		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_apikey_secret_revision where bind_id = ? and rolled_back_at is null",
			Long.class, id)).isEqualTo(2);
	}

	@Test
	@DisplayName("应用回退前可将 v2 密文降级为旧版兼容的 v1")
	void downgradeShouldRestoreLegacyCompatibleCiphertext() {
		String legacy = new ApiKeySecretCipher(OLD_KEY).encrypt("sk_downgrade");
		long id = insertBinding(TENANT_A.tenantId(), "DOWNGRADE", legacy);
		TenantContextHolder.runWith(TENANT_A, () -> this.maintenance.reencryptBatch(10, 0));

		ApiKeySecretMaintenanceVO result = TenantContextHolder.callWith(TENANT_A,
			() -> this.maintenance.downgradeBatch(10, 0));

		assertThat(result.updated()).isOne();
		assertThat(secretCipher(id)).startsWith("AK:v1:");
		assertThat(new ApiKeySecretCipher(OLD_KEY).decrypt(secretCipher(id))).isEqualTo("sk_downgrade");
		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_apikey_secret_revision where bind_id = ? and rolled_back_at is null",
			Long.class, id)).isEqualTo(1);
		assertThat(this.jdbcTemplate.queryForList(
			"select event_json->>'operation' from lx_sys_audit_outbox", String.class))
			.contains("system:apikey:secret:downgrade");
	}

	@Test
	@DisplayName("批量大小必须受限")
	void batchSizeShouldBeBounded() {
		assertThatThrownBy(() -> this.maintenance.reencryptBatch(0))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> this.maintenance.verifyBatch(501))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private long insertBinding(long tenantId, String customerCode, String cipher) {
		long id = IdGenerator.nextId();
		this.jdbcTemplate.update("""
			insert into apisix_ak_custom_binds
				(id, tenant_id, customer_code, customer_name, app_key, secret_key, status, sync_status, version)
			values (?, ?, ?, ?, ?, ?, 1, 'SYNCED', 0)
			""", id, tenantId, customerCode, customerCode, "ak_" + id, cipher);
		return id;
	}

	private String secretCipher(long id) {
		return this.jdbcTemplate.queryForObject(
			"select secret_key from apisix_ak_custom_binds where id = ?", String.class, id);
	}

	private static String temporaryKey() {
		byte[] material = new byte[32];
		new SecureRandom().nextBytes(material);
		return Base64.getEncoder().encodeToString(material);
	}
}
