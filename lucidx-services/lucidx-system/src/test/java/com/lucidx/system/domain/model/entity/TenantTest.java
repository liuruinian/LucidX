package com.lucidx.system.domain.model.entity;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 租户聚合的纯内存规则：不碰 Spring、不碰数据库。
 */
@DisplayName("租户聚合")
class TenantTest {

	private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 12, 14, 10, 0, 0, 0, ZoneOffset.ofHours(8));

	private static Tenant create(String code, String name, String isolation, String schemaName) {
		return Tenant.create(1L, code, name, null, isolation, schemaName, null, null, null);
	}

	@Test
	void onlyTheDedicatedPlatformTypeMayUseTheReservedCodeAndItCannotExpire() {
		assertThatThrownBy(() -> create("platform", "企业", "ROW", null))
			.isInstanceOf(ServiceException.class);
		Tenant platform = Tenant.create(1L, "platform", "平台", Tenant.TYPE_PLATFORM, null, null, null, null, null);
		assertThatThrownBy(() -> platform.limit(NOW, null)).isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> Tenant.create(1L, "platform", "平台", Tenant.TYPE_PLATFORM,
			null, null, null, NOW, null)).isInstanceOf(ServiceException.class);
	}

	@Test
	void boundDomainsRequireCompleteHostLabelsAndAreCaseInsensitive() {
		Tenant current = create("fixture", "测试企业", "ROW", null);
		assertThat(current.updateContact("", "", "  API-1.Example.COM  ").getBoundDomain())
			.isEqualTo("api-1.example.com");
		for (String domain : new String[]{"a..b", "a-.b", "a.-b", "a.", "a".repeat(64) + ".com"}) {
			assertThatThrownBy(() -> current.updateContact("", "", domain)).as(domain)
				.isInstanceOf(ServiceException.class);
		}
	}

	@Test
	@DisplayName("新建：会话版本从 0 开始、状态 ACTIVE、类型缺省 ENTERPRISE")
	void createShouldStartAtZeroVersion() {
		Tenant tenant = create("tenant-a", "A 公司", null, null);

		assertThat(tenant.getSessionVersion()).isZero();
		assertThat(tenant.active()).isTrue();
		assertThat(tenant.getTenantType()).isEqualTo(Tenant.TYPE_ENTERPRISE);
		assertThat(tenant.getIsolationMode()).isEqualTo(IsolationMode.ROW.name());
	}

	@Test
	@DisplayName("启停：状态真的变化才递增会话版本")
	void changeStatusShouldBumpVersionOnlyWhenChanged() {
		Tenant tenant = create("tenant-a", "A 公司", null, null);

		Tenant disabled = tenant.changeStatus("disabled");
		assertThat(disabled.active()).isFalse();
		assertThat(disabled.getSessionVersion()).isEqualTo(1L);

		assertThat(disabled.changeStatus("DISABLED"))
			.as("幂等启停不应把在线用户踢下线")
			.isSameAs(disabled);

		assertThat(disabled.changeStatus("ACTIVE").getSessionVersion()).isEqualTo(2L);
	}

	@Test
	@DisplayName("平台租户不允许停用或删除")
	void platformTenantShouldNotBeDisabledOrDeleted() {
		Tenant platform = Tenant.create(1L, "platform", "平台", Tenant.TYPE_PLATFORM,
			null, null, null, null, null);

		assertThat(platform.platform()).isTrue();
		assertThatThrownBy(() -> platform.changeStatus("DISABLED"))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
		assertThatThrownBy(platform::checkDeletable)
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("平台租户不允许删除");
	}

	@Test
	@DisplayName("平台租户编码必须是 platform")
	void platformTenantCodeShouldBeFixed() {
		assertThatThrownBy(() -> Tenant.create(1L, "acme", "平台", Tenant.TYPE_PLATFORM,
			null, null, null, null, null))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("platform");
	}

	@Test
	@DisplayName("租户编码规则：小写字母开头，禁止大写/空格/中文")
	void tenantCodeShouldFollowPattern() {
		assertThatThrownBy(() -> create("Tenant-A", "A", null, null))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("租户编码");
		assertThatThrownBy(() -> create("租户", "A", null, null))
			.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> create("a", "A", null, null))
			.as("至少 2 个字符")
			.isInstanceOf(ServiceException.class);
	}

	@Test
	@DisplayName("SCHEMA 隔离必须带 schemaName，DATASOURCE 必须带 dsKey")
	void isolationSpecificFieldsShouldBeRequired() {
		assertThatThrownBy(() -> create("tenant-a", "A", "SCHEMA", null))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("schemaName");
		assertThatThrownBy(() -> create("tenant-a", "A", "DATASOURCE", null))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("dsKey");
	}

	@Test
	@DisplayName("改名与限制调整不影响会话版本")
	void profileChangesShouldNotBumpVersion() {
		Tenant tenant = create("tenant-a", "A 公司", null, null)
			.changeStatus("DISABLED");

		Tenant renamed = tenant.rename("A 集团");
		Tenant limited = renamed.limit(NOW, 50);

		assertThat(limited.getTenantName()).isEqualTo("A 集团");
		assertThat(limited.getExpireAt()).isEqualTo(NOW);
		assertThat(limited.getMaxUsers()).isEqualTo(50);
		assertThat(limited.getSessionVersion()).isEqualTo(tenant.getSessionVersion());
	}

	@Test
	@DisplayName("到期判定：恰好到期算过期，null 表示长期有效")
	void expiredShouldTreatNowAsExpired() {
		assertThat(create("tenant-a", "A", null, null).expired(NOW)).isFalse();
		assertThat(create("tenant-a", "A", null, null).limit(NOW, null).expired(NOW)).isTrue();
	}

	@Test
	@DisplayName("restore 不做业务校验：历史数据不能一读就抛异常")
	void restoreShouldSkipValidation() {
		Tenant restored = Tenant.restore(9L, "Legacy_Code", "", "UNKNOWN", "ROW", null, null,
			"ACTIVE", null, null, 0L);

		assertThat(restored.getTenantCode()).isEqualTo("Legacy_Code");
		assertThat(restored.getSessionVersion()).isZero();
	}
}
