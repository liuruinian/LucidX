package com.lucidx.system.app;

import java.sql.Connection;
import java.util.List;
import java.util.Set;

import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.RolePageQuery;
import com.lucidx.system.app.dto.UserUpdateCmd;
import com.lucidx.system.app.service.DataScopeQueryService;
import com.lucidx.system.app.service.FieldPolicyQueryService;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.service.RoleQueryService;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.vo.RoleVO;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.Tenant;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import(PolicySnapshotIntegrationTest.SqlMeasurement.class)
class PolicySnapshotIntegrationTest extends AbstractPersistenceIntegrationTest {
	private static final Logger log = LoggerFactory.getLogger(PolicySnapshotIntegrationTest.class);

	private static final String READ = "system:user:list";

	private static final long TENANT = 70911L;

	private static final long USER = 70912L;

	private final UserCommandService users;

	private final PermissionQueryService permissions;

	private final DataScopeQueryService scopes;

	private final FieldPolicyQueryService fields;

	private final RoleGateway roles;

	private final TenantGateway tenants;

	private final Statements statements;

	@Autowired
	PolicySnapshotIntegrationTest(
		JdbcTemplate jdbcTemplate,
		UserCommandService users,
		PermissionQueryService permissions,
		DataScopeQueryService scopes,
		FieldPolicyQueryService fields,
		RoleGateway roles,
		TenantGateway tenants,
		Statements statements
	) {
		super(jdbcTemplate);
		this.users = users;
		this.permissions = permissions;
		this.scopes = scopes;
		this.fields = fields;
		this.roles = roles;
		this.tenants = tenants;
		this.statements = statements;
	}

	@BeforeEach
	void prepare() {
		this.jdbcTemplate.update("""
			insert into lx_sys_tenant(id, tenant_code, tenant_name, tenant_type)
			values (70911, 'policy-test', '权限测试', 'ENTERPRISE'),
					(70915, 'policy-other', '隔离租户', 'ENTERPRISE')
			""");
		this.jdbcTemplate.update("""
			insert into lx_sys_user(id, tenant_id, username, password_hash)
			values (70912, 70911, 'tester', 'no-login')
			""");
		this.jdbcTemplate.update("""
			insert into lx_sys_organization(id, tenant_id, organization_code, organization_name)
			values (70913, 70911, 'policy-org', '权限组织')
			""");
		this.jdbcTemplate.update("""
			insert into lx_sys_tenant_resource(tenant_id, resource_id)
			values (70911, 1200), (70911, 1207)
			""");
		addRoles(1, 1);
	}

	@AfterEach
	void cleanup() {
		this.jdbcTemplate.update("delete from lx_sys_user_role where user_id = 70912");
		this.jdbcTemplate.update("delete from lx_sys_tenant_resource where tenant_id = 70911");
		this.jdbcTemplate.update("delete from lx_sys_role_resource where role_id between 71101 and 71200");
		this.jdbcTemplate.update("delete from lx_sys_role where tenant_id = 70911");
		this.jdbcTemplate.update("delete from lx_sys_user where tenant_id = 70911");
		this.jdbcTemplate.update("delete from lx_sys_organization where tenant_id = 70911");
		this.jdbcTemplate.update("delete from lx_sys_tenant where id in (70911, 70915)");
	}

	@Test
	void rolePageCountsVisibleRowsInOneReadAndKeepsTotalOnAnEmptyPage() {
		LxTenant local = LxTenant.of(TENANT, "policy-test", IsolationMode.ROW, 0L);
		LxTenant other = LxTenant.of(70915L, "policy-other", IsolationMode.ROW, 0L);
		addRoles(2, 3);
		this.jdbcTemplate.update("""
			update lx_sys_role set created_at = timestamp '2026-01-01 00:00:00'
			where tenant_id = 70911
			""");

		TenantContextHolder.runWith(local, () -> {
			int reads = this.statements.count(() -> {
				PageResult<Role> first = this.roles.page("polICy_", null, 1, 2);
				assertThat(first.total()).isEqualTo(3L);
				assertThat(first.records()).hasSize(2);
			});
			assertThat(reads).isOne();
			assertThat(this.roles.page(null, null, 1, 2).records()).extracting(Role::getId)
				.containsExactly(71103L, 71102L);
			assertThat(this.roles.page(null, null, 2, 2).records()).extracting(Role::getId)
				.containsExactly(71101L);
			PageResult<Role> overflow = this.roles.page("自定义", null, 3, 2);
			assertThat(overflow.total()).isEqualTo(3L);
			assertThat(overflow.records()).isEmpty();
			assertThat(this.roles.page(null, "DISABLED", 1, 2).total()).isZero();
		});
		TenantContextHolder.runWith(other, () -> {
			assertThat(this.roles.page("policy", null, 1, 2).total()).isZero();
			assertThat(this.roles.page(null, null, 2, 2).total()).isZero();
		});
	}

	@Test
	void roleListDoesNotOpenAnAdditionalReadTransaction(@Autowired RoleQueryService service) {
		LxTenant local = LxTenant.of(TENANT, "policy-test", IsolationMode.ROW, 0L);
		TenantContextHolder.runWith(local, () -> this.statements.expectSingleRead(() -> {
			PageResult<RoleVO> page = service.page(new RolePageQuery());
			assertThat(page.total()).isOne();
		}));
	}

	@Test
	void sessionGuardReadsFreshStateWithoutOpeningAnotherTransaction(
			@Autowired TenantQueryService service) {
		this.statements.expectSingleRead(() -> service.snapshotById(TENANT));
		this.jdbcTemplate.update("update lx_sys_tenant set session_version = 1 where id = 70911");
		assertThat(service.snapshotById(TENANT).sessionVersion()).isOne();
	}

	@Test
	void startupChecksAccessMappingWithOneRead(
			@Autowired @Qualifier("tenantAccessReadiness") ApplicationRunner readiness) {
		this.statements.expectSingleRead(() -> {
			try {
				readiness.run(new DefaultApplicationArguments());
			}
			catch (Exception failure) {
				throw new AssertionError(failure);
			}
		});
	}

	@Test
	void loginReadsOnlyCurrentAccessFieldsByTenantCode(@Autowired TenantQueryService service) {
		TenantInfoDTO expected = service.snapshotById(TENANT);
		this.statements.expectSingleRead(() ->
			assertThat(service.snapshotByCode("policy-test")).isEqualTo(expected));
		this.jdbcTemplate.update("update lx_sys_tenant set session_version = 2 where id = 70911");
		assertThat(service.snapshotByCode("policy-test").sessionVersion()).isEqualTo(2L);
	}

	@Test
	void policySqlCostIsConstantFromOneThroughOneHundredCustomRoles() {
		List<Integer> one = queries(1);
		List<Integer> cached = queries(1);
		addRoles(2, 100);

		List<Integer> hundred = queries(100);

		log.info("SQL count (grants, data, fields) one={} cached={} hundred={}", one, cached, hundred);
		assertThat(hundred).isEqualTo(one);
		for (int index = 0; index < one.size(); index++) {
			assertThat(one.get(index)).isBetween(1, 18);
			assertThat(cached.get(index)).isBetween(1, 3);
		}
	}

	@Test
	void directRevocationAndDirectoryChangesCannotBeHiddenByWarmSnapshots() {
		queries(1);
		this.jdbcTemplate.update("update lx_sys_organization set status = 'DISABLED' where id = 70913");
		this.jdbcTemplate.update("delete from lx_sys_role_resource where role_id = 71101 and resource_id = 1207");

		assertThat(this.scopes.snapshot(TENANT, USER, 0, READ).organizationIds()).isEmpty();
		assertThat(this.fields.snapshot(TENANT, USER, 0, READ).access("system:user:field:email"))
			.isEqualTo(FieldAccess.hidden());
		assertThat(this.permissions.snapshot(TENANT, USER).permissions()).containsExactly(READ);

		this.jdbcTemplate.update("update lx_sys_tenant set session_version = 8 where id = 70911");
		assertThatThrownBy(() -> this.fields.snapshot(TENANT, USER, 0, READ)).isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> this.scopes.snapshot(TENANT, USER, 0, READ)).isInstanceOf(ServiceException.class);
		this.jdbcTemplate.update("update lx_sys_user set status = 'DISABLED' where id = 70912");
		assertThatThrownBy(() -> this.permissions.snapshot(TENANT, USER)).isInstanceOf(ServiceException.class);
	}

	@Test
	void disabledOrDeletedUserInvalidatesOnlyThatUsersClaims() {
		LxTenant context = LxTenant.of(TENANT, "policy-test", IsolationMode.ROW, 0L);
		UserUpdateCmd update = new UserUpdateCmd();
		update.setId(USER);
		update.setStatus("DISABLED");

		TenantContextHolder.runWith(context, () -> this.users.update(update));

		assertThat(this.jdbcTemplate.queryForObject(
				"select user_session_version from lx_sys_user where id=?", Long.class, USER)).isOne();
		assertThat(this.tenants.findById(TENANT).orElseThrow().getSessionVersion()).isZero();
		TenantContextHolder.runWith(context, () -> this.users.delete(USER));
		assertThat(this.jdbcTemplate.queryForObject(
				"select count(*) from lx_sys_user where id=?", Long.class, USER)).isZero();
		assertThat(this.tenants.findById(TENANT).orElseThrow().getSessionVersion()).isZero();
	}

	@Test
	void staleTenantUpdateCannotRestoreAnOlderSessionVersion() {
		Tenant before = this.tenants.findById(TENANT).orElseThrow();
		this.tenants.bumpSessionVersion(TENANT);

		assertThatThrownBy(() -> this.tenants.update(before.rename("迟到的更新"))).isInstanceOf(ServiceException.class);

		assertThat(this.tenants.findById(TENANT).orElseThrow().getSessionVersion()).isEqualTo(1);
	}

	@Test
	void changingGlobalResourceGrantsRevokesOnlyTheAffectedTenants() {
		String original = this.jdbcTemplate.queryForObject("select status from lx_sys_resource where id = 1207",
				String.class);
		long unaffectedVersion = this.tenants.findById(70915L).orElseThrow().getSessionVersion();
		try {
			queries(1);

			this.jdbcTemplate.update("update lx_sys_resource set status = 'DISABLED' where id = 1207");

			assertThat(this.tenants.findById(TENANT).orElseThrow().getSessionVersion()).isEqualTo(1);
			assertThat(this.tenants.findById(70915L).orElseThrow().getSessionVersion()).isEqualTo(unaffectedVersion);
			assertThat(this.permissions.snapshot(TENANT, USER).permissions()).containsExactly(READ);
		}
		finally {
			this.jdbcTemplate.update("update lx_sys_resource set status = ? where id = 1207", original);
		}
	}

	@Test
	void batchGrantLookupDoesNotReadGlobalLinksForForeignRoleIds() {
		LxTenant other = LxTenant.of(70915L, "policy-other", IsolationMode.ROW, 0L);

		Set<Long> grants = TenantContextHolder.callWith(other,
				() -> this.roles.findResourceIdsByRoleIds(List.of(71101L)));

		assertThat(grants).isEmpty();
	}

	private List<Integer> queries(int count) {
		int grants = this.statements.count(() ->
			assertThat(this.permissions.snapshot(TENANT, USER).roles()).hasSize(count));
		int data = this.statements.count(() -> assertThat(this.scopes.snapshot(TENANT, USER, 0, READ).organizationIds())
			.containsExactly(70913L));
		int field = this.statements.count(() ->
			assertThat(this.fields.snapshot(TENANT, USER, 0, READ).access("system:user:field:email").read())
			.isEqualTo(FieldAccess.Read.RAW));
		return List.of(grants, data, field);
	}

	private void addRoles(int start, int end) {
		this.jdbcTemplate.update("""
			insert into lx_sys_role(id, tenant_id, role_code, role_name, data_scope)
			select 71100 + n, 70911, 'POLICY_' || n, '自定义角色', 'CUSTOM'
			from generate_series(?, ?) n
			""", start, end);
		this.jdbcTemplate.update("""
			insert into lx_sys_user_role(user_id, role_id)
			select 70912, 71100 + n from generate_series(?, ?) n
			""", start, end);
		this.jdbcTemplate.update("""
			insert into lx_sys_role_resource(role_id, resource_id)
			select 71100 + n, resource from generate_series(?, ?) n cross join (values (1200), (1207)) v(resource)
			""", start, end);
		this.jdbcTemplate.update("""
			insert into lx_sys_role_scope_organization(tenant_id, role_id, organization_id)
			select 70911, 71100 + n, 70913 from generate_series(?, ?) n
			""", start, end);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class SqlMeasurement {
		@Bean
		Statements statementCounter() {
			return new Statements();
		}

		@Bean
		ConfigurationCustomizer countPreparedStatements(Statements statements) {
			return configuration -> configuration.addInterceptor(statements);
		}
	}

	@Intercepts(@Signature(type = StatementHandler.class, method = "prepare", args = {Connection.class, Integer.class}))
	static class Statements implements Interceptor {
		private final ThreadLocal<Integer> current = new ThreadLocal<>();

		private final ThreadLocal<Boolean> singleRead = new ThreadLocal<>();

		void expectSingleRead(Runnable query) {
			this.singleRead.set(true);
			try {
				assertThat(count(query)).isOne();
			}
			finally {
				this.singleRead.remove();
			}
		}

		@Override
		public Object intercept(Invocation invocation) throws Throwable {
			if (Boolean.TRUE.equals(this.singleRead.get())) {
				Connection connection = (Connection) invocation.getArgs()[0];
				assertThat(connection.getAutoCommit()).isTrue();
				StatementHandler handler = (StatementHandler) invocation.getTarget();
				assertThat(handler.getBoundSql().getSql().toLowerCase(java.util.Locale.ROOT))
					.doesNotContain("contact_person", "contact_phone", "bound_domain", "created_by", "updated_by");
			}
			if (this.current.get() != null) {
				this.current.set(this.current.get() + 1);
			}
			return invocation.proceed();
		}

		int count(Runnable query) {
			this.current.set(0);
			try {
				query.run();
				return this.current.get();
			}
			finally {
				this.current.remove();
			}
		}
	}
}
