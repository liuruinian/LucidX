package com.lucidx.system.app;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.TenantCreateCmd;
import com.lucidx.system.app.dto.TenantPageQuery;
import com.lucidx.system.app.dto.TenantStatusCmd;
import com.lucidx.system.app.dto.TenantUpdateCmd;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.TenantCommandService;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.vo.TenantDeletionVO;
import com.lucidx.system.app.vo.TenantVO;
import com.lucidx.test.support.container.LxPostgresContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 租户域端到端验收（真实 PostgreSQL + 真实 MyBatis-Plus 拦截器链）。
 *
 * <p>只装配 app 与 infrastructure 两层，不启动 Web：这里要验证的是用例与持久化，
 * Controller 的权限注解由 S3-8 的鉴权链路用例覆盖。</p>
 *
 * <p>为什么不用 H2：部分唯一索引、{@code timestamptz}、{@code limit} 语法在 H2 上都与 PG 有差异，
 * 用内存库测出来的"通过"没有意义（设计 6.4 红线）。</p>
 */
@SpringBootTest(classes = TenantServiceIntegrationTest.TestApplication.class,
	webEnvironment = SpringBootTest.WebEnvironment.NONE,
	properties = {
		"spring.flyway.enabled=true",
		"spring.flyway.locations=classpath:db/migration",
		// 独立 schema：与其他容器用例（会 clean 整个 public schema）互不干扰
		"spring.flyway.schemas=lx_tenant_test",
		"spring.flyway.default-schema=lx_tenant_test",
		"spring.flyway.create-schemas=true",
		"spring.datasource.hikari.maximum-pool-size=4",
		"spring.datasource.hikari.schema=lx_tenant_test",
		// 不连真实 Nacos：容器用例只验证持久化链路，配置应该来自本注解
		"spring.cloud.nacos.config.enabled=false",
		"spring.cloud.nacos.discovery.enabled=false",
		"spring.cloud.nacos.server-addr=127.0.0.1:1",
		"spring.cloud.nacos.config.import-check.enabled=false",
		"lucidx.tenant.ignore-tables=lx_sys_tenant,lx_sys_resource,lx_sys_role_resource,"
			+ "lx_sys_user_role,lx_sys_tenant_resource,lx_sys_product_package,"
			+ "lx_sys_product_package_resource,lx_sys_dict_type,lx_sys_dict_item,"
			+ "apisix_ak_custom_routes,apisix_openapi_routes"
	})
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("租户域端到端")
class TenantServiceIntegrationTest {

	private final TenantCommandService tenantCommandService;
	private final TenantQueryService tenantQueryService;
	private final RoleCommandService roles;
	private final JdbcTemplate jdbcTemplate;

	@Autowired
	TenantServiceIntegrationTest(
		TenantCommandService tenantCommandService,
		TenantQueryService tenantQueryService,
		RoleCommandService roles,
		JdbcTemplate jdbcTemplate
	) {
		this.tenantCommandService = tenantCommandService;
		this.tenantQueryService = tenantQueryService;
		this.roles = roles;
		this.jdbcTemplate = jdbcTemplate;
	}

	@DynamicPropertySource
	static void datasource(DynamicPropertyRegistry registry) {
		PostgreSQLContainer<?> postgres = LxPostgresContainer.get();
		registry.add("spring.datasource.url", () -> postgres.getJdbcUrl() + "&currentSchema=lx_tenant_test");
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
		registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
	}

	private static TenantCreateCmd cmd(String code, String name) {
		TenantCreateCmd cmd = new TenantCreateCmd();
		cmd.setTenantCode(code);
		cmd.setTenantName(name);
		return cmd;
	}

	private static TenantStatusCmd status(long id, String status) {
		TenantStatusCmd cmd = new TenantStatusCmd();
		cmd.setId(id);
		cmd.setStatus(status);
		return cmd;
	}

	@BeforeEach
	void cleanTable() {
		// 物理清空：租户表是全局限定表，测试之间不共享任何状态
		this.jdbcTemplate.execute("""
			truncate table lx_sys_role_scope_organization, lx_sys_role_scope_department,\
			\slx_sys_user_department, lx_sys_user_post, lx_sys_department,\s\
			"""
			+ "lx_sys_post, lx_sys_organization, lx_sys_tenant");
	}

	@Test
	void validityFiltersAreIndependentOfStatusAndAppliedBeforePagination() {
		this.tenantCommandService.create(cmd("unlimited", "长期企业"));
		long expired = this.tenantCommandService.create(cmd("past", "到期企业"));
		long soon = this.tenantCommandService.create(cmd("soon", "临期企业"));
		long future = this.tenantCommandService.create(cmd("future", "远期企业"));
		this.jdbcTemplate.update("update lx_sys_tenant set expire_at = current_timestamp - interval '1 day' where id=?",
				expired);
		this.jdbcTemplate.update("update lx_sys_tenant set expire_at = current_timestamp + interval '1 day' where id=?",
				soon);
		this.jdbcTemplate.update("update lx_sys_tenant set expire_at=current_timestamp + interval '60 days' where id=?",
				future);
		this.tenantCommandService.changeStatus(status(expired, "DISABLED"));
		TenantPageQuery query = new TenantPageQuery();
		query.setPageSize(1);
		query.setValidity("EXPIRING");
		PageResult<TenantVO> result = this.tenantQueryService.page(query);
		assertThat(result.total()).isOne();
		assertThat(result.records().getFirst().getId()).isEqualTo(soon);
		query.setValidity("UNLIMITED");
		assertThat(this.tenantQueryService.page(query).records().getFirst().getTenantCode()).isEqualTo("unlimited");
		query.setValidity("EXPIRED");
		query.setStatus("ACTIVE");
		assertThat(this.tenantQueryService.page(query).total()).isZero();
		query.setStatus("DISABLED");
		assertThat(this.tenantQueryService.page(query).records().getFirst().getId()).isEqualTo(expired);
	}

	@Test
	void pageHonorsWhitelistedTenantSorting() {
		this.tenantCommandService.create(cmd("alpha", "首位企业"));
		this.tenantCommandService.create(cmd("zulu", "末位企业"));
		TenantPageQuery query = new TenantPageQuery();
		query.setOrderBy("tenant_code");
		query.setOrderDirection("ASC");
		assertThat(this.tenantQueryService.page(query).records())
			.extracting(TenantVO::getTenantCode)
			.containsExactly("alpha", "zulu");
	}

	@Test
	void pageMatchesLiteralKeywordsAndContactsWithoutTreatingWildcardsAsPatterns() {
		TenantCreateCmd special = cmd("acme_1", "研发 A&B 50%");
		special.setContactPerson("李工");
		long id = this.tenantCommandService.create(special);
		this.tenantCommandService.create(cmd("acmex1", "其他企业"));
		for (String term : new String[]{"_", "%", "  Acme_1 ", "李工", "A&B"}) {
			TenantPageQuery query = new TenantPageQuery();
			query.setKeyword(term);
			assertThat(this.tenantQueryService.page(query).records()).as(term)
				.singleElement().satisfies(tenant -> assertThat(tenant.getId()).isEqualTo(id));
		}
	}

	@Test
	void staleFormDoesNotRestoreOldContactOrDisableAnUpdatedTenant() {
		long id = this.tenantCommandService.create(cmd("profile", "并发编辑"));
		TenantVO original = this.tenantQueryService.detail(id);
		assertThat(original.getRevision()).isNotBlank();
		TenantUpdateCmd update = new TenantUpdateCmd();
		update.setId(id);
		update.setContactPerson("已保存");
		update.setExpectedRevision(original.getRevision());
		this.tenantCommandService.update(update);
		update.setContactPerson("过期修改");
		assertThatThrownBy(() -> this.tenantCommandService.update(update))
			.isInstanceOfSatisfying(ServiceException.class,
				ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));
		TenantStatusCmd stale = status(id, "DISABLED");
		stale.setExpectedRevision(original.getRevision());
		assertThatThrownBy(() -> this.tenantCommandService.changeStatus(stale))
			.isInstanceOf(ServiceException.class);
		TenantVO current = this.tenantQueryService.detail(id);
		assertThat(current.getStatus()).isEqualTo("ACTIVE");
		assertThat(current.getContactPerson()).isEqualTo("已保存");
	}

	@Test
	void reducingQuotaBelowActiveAndDisabledAccountsLeavesProfileUnchanged() {
		long id = this.tenantCommandService.create(cmd("capacity", "原企业"));
		this.jdbcTemplate.update("""
			insert into lx_sys_user(id, tenant_id, username, password_hash, status)
			values (?, ?, 'member1', gen_random_uuid()::text, 'ACTIVE'),
				(?, ?, 'member2', gen_random_uuid()::text, 'DISABLED')
			""", id + 1, id, id + 2, id);
		TenantUpdateCmd update = new TenantUpdateCmd();
		update.setId(id);
		update.setTenantName("不应覆盖");
		update.setMaxUsers(1);
		assertThat(this.tenantQueryService.detail(id).getUsedAccounts()).isEqualTo(2L);
		assertThat(this.tenantQueryService.page(new TenantPageQuery()).records())
			.singleElement().satisfies(value -> assertThat(value.getUsedAccounts()).isEqualTo(2L));
		assertThatThrownBy(() -> this.tenantCommandService.update(update)).isInstanceOf(ServiceException.class)
			.hasMessageContaining("2");
		assertThat(this.tenantQueryService.detail(id).getTenantName()).isEqualTo("原企业");
		assertThatThrownBy(() -> this.tenantCommandService.delete(id)).isInstanceOf(ServiceException.class)
			.hasMessageContaining("账号");
	}

	@Test
	void deletionRechecksNewReferencesAndStaleRevisionsBeforeRemovingTheRecord() {
		long id = this.tenantCommandService.create(cmd("check_again", "删除复核"));
		TenantDeletionVO first = this.tenantQueryService.deletion(id);
		assertThat(first.blockers()).isEmpty();
		this.jdbcTemplate.update("""
			insert into lx_sys_role(id, tenant_id, role_code, role_name) values (?, ?, 'STAFF', '新增角色')
			""", id, id);
		assertThatThrownBy(() -> this.tenantCommandService.delete(id, first.revision()))
			.isInstanceOf(ServiceException.class).hasMessageContaining("角色");
		this.jdbcTemplate.update("delete from lx_sys_role where tenant_id=?", id);
		TenantStatusCmd disable = status(id, "DISABLED");
		disable.setExpectedRevision(first.revision());
		this.tenantCommandService.changeStatus(disable);
		assertThatThrownBy(() -> this.tenantCommandService.delete(id, first.revision()))
			.isInstanceOfSatisfying(ServiceException.class,
				error -> assertThat(error.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));
		this.tenantCommandService.delete(id, this.tenantQueryService.deletion(id).revision());
		assertThatThrownBy(() -> this.tenantQueryService.deletion(id)).isInstanceOf(ServiceException.class);
	}

	@Test
	void deletionPreflightIdentifiesPlatformAndPackageWithoutMutatingThem() {
		TenantCreateCmd create = cmd("platform", "平台");
		create.setTenantType("PLATFORM");
		long platform = this.tenantCommandService.create(create);
		assertThat(this.tenantQueryService.deletion(platform).blockers()).containsExactly("平台租户不允许删除");
		long id = this.tenantCommandService.create(cmd("with_plan", "已绑定"));
		this.jdbcTemplate.update("update lx_sys_tenant set package_id = 81099 where id = ?", id);
		assertThat(this.tenantQueryService.deletion(id).blockers()).contains("已绑定产品包，请先解绑");
		assertThatThrownBy(() -> this.tenantCommandService.delete(id))
			.isInstanceOf(ServiceException.class).hasMessageContaining("产品包");
		assertThat(this.tenantQueryService.detail(id).getPackageId()).isEqualTo(81099L);
	}

	@Test
	void delayedRoleCreationCannotOrphanRecordsAfterTenantDeletion() {
		long id = this.tenantCommandService.create(cmd("archived", "待删除的企业"));
		LxTenant stale = LxTenant.of(id, "archived", IsolationMode.ROW, 0L);
		RoleCreateCmd role = new RoleCreateCmd();
		role.setRoleCode("NEW_MEMBER");
		role.setRoleName("延迟提交的角色");
		this.tenantCommandService.delete(id);
		assertThatThrownBy(() -> TenantContextHolder.runWith(stale, () -> this.roles.create(role)))
			.isInstanceOfSatisfying(ServiceException.class,
				error -> assertThat(error.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode()));
		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_role where tenant_id=?",
			Integer.class, id)).isZero();
	}

	@Test
	void deletionWithRolesIsRejectedWithoutLeavingOrphans() {
		long id = this.tenantCommandService.create(cmd("has_roles", "存在角色"));
		this.jdbcTemplate.update("""
			insert into lx_sys_role(id, tenant_id, role_code, role_name)
			values (?, ?, 'LIMITED', '成员')
			""", id, id);
		assertThatThrownBy(() -> this.tenantCommandService.delete(id)).isInstanceOf(ServiceException.class)
			.hasMessageContaining("角色");
		assertThat(this.tenantQueryService.detail(id).getTenantCode()).isEqualTo("has_roles");
		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_role where tenant_id=?",
			Integer.class, id)).isOne();
	}

	@Test
	@DisplayName("建租户：落在库里、session_version=0、状态 ACTIVE")
	void createShouldPersistWithZeroSessionVersion() {
		long id = this.tenantCommandService.create(cmd("acme", "ACME 公司"));

		TenantVO detail = this.tenantQueryService.detail(id);
		assertThat(detail.getTenantCode()).isEqualTo("acme");
		assertThat(detail.getSessionVersion()).isZero();
		assertThat(detail.getStatus()).isEqualTo("ACTIVE");
		assertThat(detail.getTenantType()).isEqualTo("ENTERPRISE");

		assertThat(this.jdbcTemplate.queryForObject(
			"select session_version from lx_sys_tenant where id = ?", Long.class, id)).isZero();
	}

	@Test
	@DisplayName("编码重复：抛 CONFLICT（数据库部分唯一索引兜底）")
	void duplicateCodeShouldConflict() {
		this.tenantCommandService.create(cmd("acme", "ACME"));

		assertThatThrownBy(() -> this.tenantCommandService.create(cmd("acme", "ACME 二号")))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.CONFLICT.getCode());
	}

	@Test
	@DisplayName("停用后 session_version +1，再启用 +2；重复停用不再递增")
	void disableShouldBumpSessionVersion() {
		long id = this.tenantCommandService.create(cmd("acme", "ACME"));

		this.tenantCommandService.changeStatus(status(id, "DISABLED"));
		assertThat(versionOf(id)).isEqualTo(1L);
		assertThat(this.tenantQueryService.detail(id).getStatus()).isEqualTo("DISABLED");

		this.tenantCommandService.changeStatus(status(id, "DISABLED"));
		assertThat(versionOf(id)).as("幂等操作不应递增版本").isEqualTo(1L);

		this.tenantCommandService.changeStatus(status(id, "ACTIVE"));
		assertThat(versionOf(id)).isEqualTo(2L);
	}

	@Test
	@DisplayName("平台租户不允许停用：领域规则在真实链路里生效")
	void platformTenantShouldNotBeDisabled() {
		TenantCreateCmd createCmd = cmd("platform", "平台");
		createCmd.setTenantType("PLATFORM");
		long id = this.tenantCommandService.create(createCmd);

		assertThatThrownBy(() -> this.tenantCommandService.changeStatus(status(id, "DISABLED")))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
		assertThat(versionOf(id)).isZero();
	}

	@Test
	@DisplayName("修改：改名并清空有效期/人数上限")
	void updateShouldOverwriteNullableLimits() {
		long id = this.tenantCommandService.create(cmd("acme", "ACME"));

		TenantUpdateCmd setLimits = new TenantUpdateCmd();
		setLimits.setId(id);
		setLimits.setTenantName("ACME 集团");
		setLimits.setExpireAt(OffsetDateTime.of(2027, 1, 1, 0, 0, 0, 0, ZoneOffset.ofHours(8)));
		setLimits.setMaxUsers(100);
		this.tenantCommandService.update(setLimits);

		TenantUpdateCmd clearLimits = new TenantUpdateCmd();
		clearLimits.setId(id);
		clearLimits.setTenantName("ACME 集团");
		this.tenantCommandService.update(clearLimits);

		TenantVO detail = this.tenantQueryService.detail(id);
		assertThat(detail.getTenantName()).isEqualTo("ACME 集团");
		assertThat(detail.getExpireAt()).isNull();
		assertThat(detail.getMaxUsers()).isNull();
	}

	@Test
	@DisplayName("删除：物理删除后查不到，编码可被新租户复用")
	void deleteShouldRemoveRowPhysicallyAndFreeTheCode() {
		long id = this.tenantCommandService.create(cmd("acme", "ACME"));

		this.tenantCommandService.delete(id);

		assertThatThrownBy(() -> this.tenantQueryService.detail(id))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.NOT_FOUND.getCode());
		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_tenant where id = ?", Long.class, id)).isZero();

		long newId = this.tenantCommandService.create(cmd("acme", "ACME 重生"));
		assertThat(this.tenantQueryService.detail(newId).getTenantCode()).isEqualTo("acme");
	}

	@Test
	@DisplayName("联系人信息：新建可写入、编辑可覆盖与清空、域名归一为小写")
	void contactFieldsShouldRoundTripAndNormalize() {
		TenantCreateCmd create = cmd("acme", "ACME 公司");
		create.setContactPerson("张三");
		create.setContactPhone("13800000000");
		create.setBoundDomain("App.ACME.com");
		long id = this.tenantCommandService.create(create);

		TenantVO detail = this.tenantQueryService.detail(id);
		assertThat(detail.getContactPerson()).isEqualTo("张三");
		assertThat(detail.getContactPhone()).isEqualTo("13800000000");
		assertThat(detail.getBoundDomain()).isEqualTo("app.acme.com");
		assertThat(detail.getPackageId()).isNull();

		TenantUpdateCmd update = new TenantUpdateCmd();
		update.setId(id);
		update.setTenantName("ACME 公司");
		update.setContactPerson("李四");
		update.setContactPhone("021-12345678");
		update.setBoundDomain("portal.acme.com");
		this.tenantCommandService.update(update);
		assertThat(this.tenantQueryService.detail(id).getContactPerson()).isEqualTo("李四");
		assertThat(this.tenantQueryService.detail(id).getBoundDomain()).isEqualTo("portal.acme.com");

		TenantUpdateCmd clear = new TenantUpdateCmd();
		clear.setId(id);
		clear.setTenantName("ACME 公司");
		this.tenantCommandService.update(clear);
		assertThat(this.tenantQueryService.detail(id).getContactPerson()).isEmpty();
		assertThat(this.tenantQueryService.detail(id).getContactPhone()).isEmpty();
		assertThat(this.tenantQueryService.detail(id).getBoundDomain()).isEmpty();
	}

	@Test
	@DisplayName("分页与筛选：关键字命中编码/名称/联系人，状态过滤生效")
	void pageShouldFilterByKeywordAndStatus() {
		TenantCreateCmd acme = cmd("acme", "ACME 公司");
		acme.setContactPerson("王五");
		this.tenantCommandService.create(acme);
		this.tenantCommandService.create(cmd("globex", "Globex 公司"));
		long disabledId = this.tenantCommandService.create(cmd("initech", "Initech 公司"));
		this.tenantCommandService.changeStatus(status(disabledId, "DISABLED"));

		TenantPageQuery query = new TenantPageQuery();
		query.setKeyword("acme");
		PageResult<TenantVO> byKeyword = this.tenantQueryService.page(query);
		assertThat(byKeyword.total()).isEqualTo(1L);
		assertThat(byKeyword.records().get(0).getTenantCode()).isEqualTo("acme");

		TenantPageQuery byContact = new TenantPageQuery();
		byContact.setKeyword("王五");
		assertThat(this.tenantQueryService.page(byContact).total()).isEqualTo(1L);

		TenantPageQuery disabledQuery = new TenantPageQuery();
		disabledQuery.setStatus("DISABLED");
		assertThat(this.tenantQueryService.page(disabledQuery).total()).isEqualTo(1L);

		assertThat(this.tenantQueryService.page(new TenantPageQuery()).total()).isEqualTo(3L);
	}

	@Test
	@DisplayName("内部契约快照：按编码与按主键都返回认证所需字段")
	void snapshotShouldServeInternalContract() {
		long id = this.tenantCommandService.create(cmd("acme", "ACME"));

		assertThat(this.tenantQueryService.snapshotByCode("acme").tenantId()).isEqualTo(id);
		assertThat(this.tenantQueryService.snapshotById(id).tenantCode()).isEqualTo("acme");
		assertThat(this.tenantQueryService.snapshotByCode("acme").sessionVersionOrZero()).isZero();

		assertThatThrownBy(() -> this.tenantQueryService.snapshotByCode("  "))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.NOT_FOUND.getCode());
		assertThatThrownBy(() -> this.tenantQueryService.snapshotByCode("missing"))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.NOT_FOUND.getCode());
	}

	private long versionOf(long id) {
		return this.tenantQueryService.detail(id).getSessionVersion();
	}

	@SpringBootApplication(scanBasePackages = {
		"com.lucidx.system.app",
		"com.lucidx.system.infrastructure"
	})
	static class TestApplication {
	}
}
