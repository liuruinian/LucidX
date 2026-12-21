package com.lucidx.system.app;

import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.test.support.tenant.TenantIsolationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 用户域租户隔离三断言：直接复用框架固定模板，只实现四个钩子。
 *
 * <p>钩子全部走真实网关（→ MyBatis-Plus 租户拦截器 → 数据库），不拼 SQL 绕过拦截器，
 * 否则等于没测（设计 6.4 红线）。</p>
 */
class UserTenantIsolationTest extends AbstractPersistenceIntegrationTest {

	private static final String FAKE_HASH = "$2a$10$abcdefghijklmnopqrstuv";

	private final UserGateway userGateway;

	@Autowired
	UserTenantIsolationTest(JdbcTemplate jdbcTemplate, UserGateway userGateway) {
		super(jdbcTemplate);
		this.userGateway = userGateway;
	}

	@BeforeEach
	void cleanUp() {
		this.jdbcTemplate.execute("truncate table lx_sys_user_role");
		this.jdbcTemplate.execute("truncate table lx_sys_user_department, lx_sys_user_post, lx_sys_user");
	}

	@Nested
	class Isolation extends TenantIsolationTestSupport {

		@Override
		protected void writeAs(LxTenant tenant, long id) {
			TenantContextHolder.runWith(tenant, () -> UserTenantIsolationTest.this.userGateway.insert(
				User.create(id, "user" + id, FAKE_HASH, null, null, null)));
		}

		@Override
		protected long countVisibleAs(LxTenant tenant) {
			return TenantContextHolder.callWith(tenant,
				() -> UserTenantIsolationTest.this.userGateway.page(null, null, 1, 500).total());
		}

		@Override
		protected long countVisiblePlatformWide() {
			return countVisibleAs(this.platformWide);
		}

		@Override
		protected Long tenantIdOf(long id) {
			// 断言"数据实际落在哪个租户"必须看物理列：DO 不声明 tenantId，
			// 用业务查询就变成用被测对象验证被测对象了
			return UserTenantIsolationTest.this.jdbcTemplate.query(
				"select tenant_id from lx_sys_user where id = ?",
				rs -> rs.next() ? rs.getLong(1) : null,
				id);
		}
	}
}
