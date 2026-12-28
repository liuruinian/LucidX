package com.lucidx.system.app;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.RolePageQuery;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.RoleQueryService;
import com.lucidx.system.app.service.TenantResourceService;
import com.lucidx.system.app.vo.RoleDiffVO;
import com.lucidx.system.app.vo.RoleVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * 角色域端到端验收：重点验证「写时展开」的落库结果与差集预览。
 *
 * <p>资源树来自 Flyway 种子，具体菜单闭包由 {@code TENANT_MENU_CLOSURE}
 * 和 {@code ROLE_MENU_CLOSURE} 定义。</p>
 */
@DisplayName("角色域端到端")
class RoleServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final LxTenant TENANT_A = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);
	private static final LxTenant TENANT_B = LxTenant.of(9002L, "tenant-b", IsolationMode.ROW, 0L);
	private static final LxTenant PLATFORM = LxTenant.of(1L, "platform", IsolationMode.ROW, 0L);
	private static final LxTenant OVERVIEW = LxTenant.platformWide(1L, "platform", 0L);

	/**
	 * 租户菜单闭包：1 MENU + 4 BUTTON + 11 API（含配置产品包按钮及租户套餐 3 个接口）
	 */
	private static final Set<Long> TENANT_MENU_CLOSURE =
		Set.of(1100L, 1101L, 1102L, 1103L, 1104L,
			1800L, 1801L, 1802L, 1803L, 1804L, 1805L, 1806L, 1807L, 1808L, 1809L, 1817L);

	/**
	 * 角色菜单闭包：1 MENU + 4 BUTTON + 7 API
	 */
	private static final Set<Long> ROLE_MENU_CLOSURE =
		Set.of(1300L, 1301L, 1302L, 1303L, 1304L, 1820L, 1821L, 1822L, 1823L, 1824L, 1825L, 1826L, 1827L);

	private final RoleCommandService roleCommandService;

	private final RoleQueryService roleQueryService;
	private final TenantResourceService pools;
	private final PlatformTransactionManager transactions;

	@Autowired
	RoleServiceIntegrationTest(
		JdbcTemplate jdbcTemplate,
		RoleCommandService roleCommandService,
		RoleQueryService roleQueryService,
		TenantResourceService pools,
		PlatformTransactionManager transactions
	) {
		super(jdbcTemplate);
		this.roleCommandService = roleCommandService;
		this.roleQueryService = roleQueryService;
		this.pools = pools;
		this.transactions = transactions;
	}

	private static <T> T as(LxTenant tenant, Supplier<T> action) {
		return TenantContextHolder.callWith(tenant, action);
	}

	private static RoleCreateCmd roleCmd(String code, String name) {
		RoleCreateCmd cmd = new RoleCreateCmd();
		cmd.setRoleCode(code);
		cmd.setRoleName(name);
		return cmd;
	}

	@BeforeEach
	void cleanUp() {
		this.jdbcTemplate.execute("truncate table lx_sys_role_resource");
		this.jdbcTemplate
				.execute("truncate table lx_sys_role_scope_organization, lx_sys_role_scope_department, lx_sys_role");
		ensureTenant(9001L, "tenant-a");
		ensureTenant(9002L, "tenant-b");
		this.jdbcTemplate.update("delete from lx_sys_tenant_resource where tenant_id in (9001, 9002)");
		this.jdbcTemplate.update("""
			insert into lx_sys_tenant (id, tenant_code, tenant_name, tenant_type)
			values (1, 'platform', '平台', 'PLATFORM')
			on conflict (id) do update set tenant_type = 'PLATFORM'
			""");
	}

	@Test
	void assignResourcesRejectsPlatformAndUnpooledResourcesForEnterprise() {
		long roleId = as(TENANT_B, () -> this.roleCommandService.create(roleCmd("ROLE_POOL", "权限池")));
		this.jdbcTemplate.update(
			"insert into lx_sys_tenant_resource(tenant_id, resource_id) values (?, ?)", 9002L, 1201L);
		long version = tenantVersion(9002L);

		assertThatThrownBy(() -> as(TENANT_B,
				() -> this.roleCommandService.previewResources(roleId, List.of(1100L))))
			.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> as(TENANT_B,
				() -> this.roleCommandService.assignResources(roleId, List.of(1201L, 1202L))))
			.isInstanceOf(ServiceException.class);
		assertThat(storedResourceIds(roleId)).isEmpty();
		assertThat(tenantVersion(9002L)).isEqualTo(version);
	}

	@Test
	void pageHonorsWhitelistedRoleSorting() {
		as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_ALPHA", "首位")));
		as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_ZULU", "末位")));
		RolePageQuery query = new RolePageQuery();
		query.setOrderBy("role_code");
		query.setOrderDirection("ASC");
		assertThat(as(TENANT_A, () -> this.roleQueryService.page(query)).records())
			.extracting(RoleVO::getRoleCode)
			.containsExactly("ROLE_ALPHA", "ROLE_ZULU");
	}

	@Test
	void grantViewLimitsEnterpriseToPoolAndIncludesDisabledParentPaths() {
		long id = as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_TREE", "权限树")));
		this.jdbcTemplate.update("""
			insert into lx_sys_tenant_resource(tenant_id, resource_id)
			values (9001, 1201), (9001, 1100), (9002, 1202)
			""");
		assertThat(as(TENANT_A, () -> this.roleQueryService.grantView(id)).selectableIds())
				.containsExactly(1201L);
		assertThat(as(TENANT_A, () -> this.roleQueryService.grantView(id)).tree())
				.singleElement().satisfies(root -> {
					assertThat(root.getId()).isEqualTo(1000L);
					assertThat(root.getChildren().getFirst().getId()).isEqualTo(1200L);
				});
		assertThatThrownBy(() -> as(TENANT_B, () -> this.roleQueryService.grantView(id)))
				.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> as(TENANT_A,
				() -> this.roleCommandService.assignSnapshot(id, List.of(1100L), List.of())))
				.isInstanceOf(ServiceException.class);
	}

	@Test
	void snapshotKeepsOnlyExplicitGrantsAndRejectsConcurrentChanges() {
		long id = as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_EXACT", "精确权限")));
		this.jdbcTemplate.update("""
			insert into lx_sys_tenant_resource(tenant_id, resource_id)
			values (9001, 1200), (9001, 1201), (9001, 1202)
			""");
		List<Long> onlyMenu = List.of(1200L);
		assertThat(as(TENANT_A, () -> this.roleCommandService.previewSnapshot(id, onlyMenu, List.of()))
				.getAdded()).containsExactly(1200L);
		as(TENANT_A, () -> this.roleCommandService.assignSnapshot(id, onlyMenu, List.of()));
		assertThat(storedResourceIds(id)).containsExactly(1200L);
		long version = tenantVersion(9001L);
		assertThat(as(TENANT_A, () -> this.roleCommandService.previewSnapshot(id, onlyMenu, onlyMenu))
				.getAdded()).isEmpty();
		as(TENANT_A, () -> this.roleCommandService.assignSnapshot(id, onlyMenu, onlyMenu));
		assertThatThrownBy(() -> as(TENANT_A,
				() -> this.roleCommandService.assignSnapshot(id, List.of(1201L), List.of())))
				.isInstanceOf(ServiceException.class)
				.extracting(error -> ((ServiceException) error).getCode()).isEqualTo(ErrorCode.CONFLICT.getCode());
		assertThat(tenantVersion(9001L)).isEqualTo(version);
		assertThat(storedResourceIds(id)).containsExactly(1200L);
		as(TENANT_A, () -> this.roleCommandService.assignSnapshot(id, List.of(), onlyMenu));
		assertThat(storedResourceIds(id)).isEmpty();
		assertThat(tenantVersion(9001L)).isEqualTo(version + 1);
	}

	@Test
	void grantingWhilePoolShrinksCannotLeaveAStaleRoleGrant() throws Exception {
		this.pools.grant(9001L, List.of(1201L));
		long id = as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_RACE", "并发")));
		try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
			Future<Integer> revoke = new TransactionTemplate(this.transactions).execute(status -> {
				as(TENANT_A, () -> this.roleCommandService.assignSnapshot(id, List.of(1201L), List.of()));
				Future<Integer> task = executor.submit(() -> this.pools.grant(9001L, List.of()));
				// 确认另一个事务确实在等待本次写入，然后释放锁，无需假设线程执行速度。
				await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until(() ->
					this.jdbcTemplate.queryForObject("""
						select exists (select 1 from pg_locks
						where not granted and pg_backend_pid() = any(pg_blocking_pids(pid)))
						""", Boolean.class));
				return task;
			});
			assertThat(revoke.get(10, TimeUnit.SECONDS)).isZero();
		}
		assertThat(storedResourceIds(id)).isEmpty();
		this.pools.grant(9001L, List.of(1201L));
		assertThat(storedResourceIds(id)).as("重新入池不得恢复已经撤销的授权").isEmpty();
	}

	@Test
	void onlyOneAdministratorMayReplaceTheSameSnapshot() throws Exception {
		this.pools.grant(9001L, List.of(1201L, 1202L));
		long id = as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_PAIR", "协作")));
		long before = tenantVersion(9001L);
		CyclicBarrier start = new CyclicBarrier(2);
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<Integer> first = executor.submit(() -> attemptGrant(start, id, 1201L));
			Future<Integer> second = executor.submit(() -> attemptGrant(start, id, 1202L));
			assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(1, ErrorCode.CONFLICT.getCode());
		}
		assertThat(storedResourceIds(id)).hasSize(1);
		assertThat(tenantVersion(9001L)).isEqualTo(before + 1);
	}

	private int attemptGrant(CyclicBarrier start, long roleId, long resourceId) throws Exception {
		start.await(10, TimeUnit.SECONDS);
		try {
			return as(TENANT_A,
				() -> this.roleCommandService.assignSnapshot(roleId, List.of(resourceId), List.of()));
		}
		catch (ServiceException failure) {
			return failure.getCode();
		}
	}

	@Test
	void tenantKeywordIsOnlyUsedInPlatformOverview() {
		as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_STAFF", "员工")));
		RolePageQuery query = new RolePageQuery();
		query.setKeyword("tenant-a");
		assertThat(as(TENANT_A, () -> this.roleQueryService.page(query)).total()).isZero();
		assertThat(as(OVERVIEW, () -> this.roleQueryService.page(query)).total()).isOne();
	}

	@Test
	void overviewShowsOwnerAndStoredGrantsWithoutAllowingWrites() {
		long id = as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_VIEW", "只读")));
		this.jdbcTemplate.update("insert into lx_sys_role_resource(role_id, resource_id) values (?, ?)",
				id, 1201L);
		RoleVO row = as(OVERVIEW, () -> this.roleQueryService.page(new RolePageQuery())).records().getFirst();
		assertThat(row.getTenantCode()).isEqualTo("tenant-a");
		assertThat(row.getReadOnly()).isTrue();
		assertThat(as(OVERVIEW, () -> this.roleQueryService.grantView(id)).resourceIds()).containsExactly(1201L);
		assertThat(as(OVERVIEW, () -> this.roleQueryService.grantView(id)).readOnly()).isTrue();
		assertThatThrownBy(() -> as(OVERVIEW,
				() -> this.roleCommandService.assignSnapshot(id, List.of(), List.of(1201L))))
				.isInstanceOf(ServiceException.class);
		assertThat(storedResourceIds(id)).containsExactly(1201L);
	}

	@Test
	@DisplayName("建角色：默认 SELF、未授权、非受保护")
	void createShouldStartWithoutResources() {
		long roleId = as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_AUDITOR", "审计员")));

		RoleVO detail = as(TENANT_A, () -> this.roleQueryService.detail(roleId));
		assertThat(detail.getRoleCode()).isEqualTo("ROLE_AUDITOR");
		assertThat(detail.getDataScope()).isEqualTo("SELF");
		assertThat(detail.getProtectedRole()).isFalse();
		assertThat(detail.getResourceIds()).isEmpty();
	}

	@Test
	@DisplayName("写时展开：勾选租户菜单 → 落库 16 行（1 MENU + 4 BUTTON + 11 API）")
	void assigningMenuShouldPersistWholeSubtree() {
		long roleId = as(PLATFORM, () -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
		long versionBefore = tenantVersion(1L);

		int expanded = as(PLATFORM, () -> this.roleCommandService.assignResources(roleId, List.of(1100L)));

		assertThat(expanded).isEqualTo(TENANT_MENU_CLOSURE.size());
		assertThat(storedResourceIds(roleId)).isEqualTo(TENANT_MENU_CLOSURE);
		assertThat(tenantVersion(1L)).as("授权变更必须让旧令牌失效").isEqualTo(versionBefore + 1);
	}

	@Test
	void provisioningRequiresAnExplicitSelectionOutsideTheExistingSystemTree() {
		long roleId = as(PLATFORM, () -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营")));

		as(PLATFORM, () -> this.roleCommandService.assignResources(roleId, List.of(1000L)));
		assertThat(storedResourceIds(roleId)).contains(1100L).doesNotContain(3600L, 3601L, 3610L, 3611L);

		as(PLATFORM, () -> this.roleCommandService.assignResources(roleId, List.of(3600L)));
		assertThat(storedResourceIds(roleId)).containsExactlyInAnyOrder(3600L, 3601L, 3610L, 3611L);
	}

	@Test
	@DisplayName("重复提交同一份授权：结果不变且不递增会话版本")
	void reassigningSameSetShouldBeIdempotent() {
		long roleId = as(PLATFORM, () -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
		as(PLATFORM, () -> this.roleCommandService.assignResources(roleId, List.of(1100L)));
		long versionAfterFirst = tenantVersion(1L);

		as(PLATFORM, () -> this.roleCommandService.assignResources(roleId, List.of(1100L, 1101L)));

		assertThat(tenantVersion(1L)).isEqualTo(versionAfterFirst);
		assertThat(storedResourceIds(roleId)).isEqualTo(TENANT_MENU_CLOSURE);
	}

	@Test
	@DisplayName("差集预览：与落库使用同一套展开逻辑")
	void previewShouldMatchExpansion() {
		long roleId = as(PLATFORM, () -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
		as(PLATFORM, () -> this.roleCommandService.assignResources(roleId, List.of(1100L)));

		RoleDiffVO diff = as(PLATFORM, () -> this.roleCommandService.previewResources(roleId, List.of(1300L)));

		assertThat(diff.getAdded()).containsExactlyInAnyOrderElementsOf(ROLE_MENU_CLOSURE);
		assertThat(diff.getRemoved()).containsExactlyInAnyOrderElementsOf(TENANT_MENU_CLOSURE);
		assertThat(diff.getTotal()).isEqualTo(ROLE_MENU_CLOSURE.size());

		// 预览不落库
		assertThat(storedResourceIds(roleId)).isEqualTo(TENANT_MENU_CLOSURE);
	}

	@Test
	@DisplayName("同租户角色编码唯一")
	void duplicateRoleCodeShouldConflict() {
		as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营")));

		assertThatThrownBy(() -> as(TENANT_A,
			() -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营二号"))))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.CONFLICT.getCode());
	}

	@Test
	@DisplayName("受保护角色不可删除")
	void protectedRoleShouldNotBeDeleted() {
		this.jdbcTemplate.update("insert into lx_sys_role (id, tenant_id, role_code, role_name, data_scope, "
			+ "protected, status) values (9301, 9001, 'ROLE_ADMIN', '管理员', 'ALL', true, 'ACTIVE')");

		assertThatThrownBy(() -> as(TENANT_A, () -> {
			this.roleCommandService.delete(9301L);
			return null;
		})).isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
	}

	@Test
	@DisplayName("删除角色：授权快照一并清理，编码可复用")
	void deleteShouldClearAuthorizations() {
		long roleId = as(PLATFORM, () -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
		as(PLATFORM, () -> this.roleCommandService.assignResources(roleId, List.of(1100L)));
		long versionBefore = tenantVersion(1L);

		as(PLATFORM, () -> {
			this.roleCommandService.delete(roleId);
			return null;
		});

		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_role_resource where role_id = ?", Long.class, roleId)).isZero();
		assertThat(tenantVersion(1L)).isEqualTo(versionBefore + 1);

		long recreated = as(PLATFORM, () -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
		assertThat(as(PLATFORM, () -> this.roleQueryService.resourceIds(recreated))).isEmpty();
	}

	@Test
	@DisplayName("跨租户：看不见、也授不了别人的角色")
	void otherTenantShouldNotTouchRole() {
		long roleA = as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营")));

		assertThatThrownBy(() -> as(TENANT_B, () -> this.roleQueryService.detail(roleA)))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.NOT_FOUND.getCode());

		assertThatThrownBy(() -> as(TENANT_B,
			() -> this.roleCommandService.assignResources(roleA, List.of(1100L))))
			.isInstanceOf(ServiceException.class);
		assertThat(storedResourceIds(roleA)).isEmpty();
	}

	@Test
	@DisplayName("分页只看本租户")
	void pageShouldStayInTenant() {
		as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
		as(TENANT_B, () -> this.roleCommandService.create(roleCmd("ROLE_SALES", "销售")));

		assertThat(as(TENANT_A, () -> this.roleQueryService.page(new RolePageQuery()).total())).isEqualTo(1L);

		RolePageQuery query = new RolePageQuery();
		query.setKeyword("sales");
		assertThat(as(TENANT_B, () -> this.roleQueryService.page(query).total())).isEqualTo(1L);
		assertThat(as(TENANT_A, () -> this.roleQueryService.page(query).total())).isZero();
	}

	private Set<Long> storedResourceIds(long roleId) {
		return Set.copyOf(this.jdbcTemplate.queryForList(
			"select resource_id from lx_sys_role_resource where role_id = ?", Long.class, roleId));
	}

	private long tenantVersion(long tenantId) {
		return this.jdbcTemplate.queryForObject(
			"select session_version from lx_sys_tenant where id = ?", Long.class, tenantId);
	}

	private void ensureTenant(long id, String code) {
		this.jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name) values (?, ?, ?) "
			+ "on conflict (id) do nothing", id, code, code);
	}
}
