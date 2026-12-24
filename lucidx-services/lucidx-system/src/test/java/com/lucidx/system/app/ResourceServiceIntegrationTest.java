package com.lucidx.system.app;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.ResourceCreateCmd;
import com.lucidx.system.app.dto.ResourceUpdateCmd;
import com.lucidx.system.app.service.ResourceCommandService;
import com.lucidx.system.app.service.ResourceQueryService;
import com.lucidx.system.app.service.TenantResourceService;
import com.lucidx.system.app.vo.ResourceVO;
import com.lucidx.system.domain.gateway.ResourceGateway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 资源域端到端验收：树 CRUD 的删除防线、权限池展开、以及按 JWT 过滤的导航树。
 */
@DisplayName("资源域端到端")
class ResourceServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final LxTenant TENANT_A = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);
	private static final LxTenant PLATFORM = LxTenant.platformWide(1L, "platform", 0L);

	/**
	 * 用户菜单闭包：1 MENU + 5 BUTTON + 10 API
	 */
	private static final Set<Long> USER_MENU_CLOSURE =
		Set.of(1200L, 1201L, 1202L, 1203L, 1204L, 1205L,
			1810L, 1811L, 1812L, 1813L, 1814L, 1815L, 1816L, 1917L, 1918L, 1919L,
			1206L, 1207L, 1208L, 1209L, 1210L, 1211L, 1212L, 1920L, 1921L);

	private final ResourceCommandService resourceCommandService;

	private final ResourceQueryService resourceQueryService;

	private final TenantResourceService tenantResourceService;

	private final ResourceGateway resourceGateway;

	private final PlatformTransactionManager transactions;

	@Autowired
	ResourceServiceIntegrationTest(
		JdbcTemplate jdbcTemplate,
		ResourceCommandService resourceCommandService,
		ResourceQueryService resourceQueryService,
		TenantResourceService tenantResourceService,
		ResourceGateway resourceGateway,
		PlatformTransactionManager transactions
	) {
		super(jdbcTemplate);
		this.resourceCommandService = resourceCommandService;
		this.resourceQueryService = resourceQueryService;
		this.tenantResourceService = tenantResourceService;
		this.resourceGateway = resourceGateway;
		this.transactions = transactions;
	}

	private static List<Long> flattenIds(List<ResourceVO> nodes) {
		return nodes.stream()
			.flatMap(vo -> java.util.stream.Stream.concat(
				java.util.stream.Stream.of(vo.getId()),
				vo.getChildren() == null ? java.util.stream.Stream.empty() : flattenIds(vo.getChildren()).stream()))
			.toList();
	}

	private static ResourceCreateCmd cmd(long parentId, String type, String scope, String code) {
		ResourceCreateCmd cmd = new ResourceCreateCmd();
		cmd.setParentId(parentId);
		cmd.setResourceType(type);
		cmd.setScope(scope);
		cmd.setResourceCode(code);
		cmd.setResourceName("集成测试" + code);
		if ("API".equals(type)) {
			cmd.setHttpMethod("GET");
			cmd.setApiPattern("/it/" + code);
		}
		return cmd;
	}

	@BeforeEach
	void setUp() {
		this.jdbcTemplate.execute("truncate table lx_sys_tenant_resource");
		this.jdbcTemplate.execute("truncate table lx_sys_role_resource");
		this.jdbcTemplate.update("delete from lx_sys_resource where resource_code like 'it:%'");
		ensureTenant(9001L, "tenant-a", "ENTERPRISE");
		ensureTenant(1L, "platform", "PLATFORM");
	}

	@AfterEach
	void clearContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	@DisplayName("整棵树：根为系统管理 DIR，下挂 7 个菜单")
	void treeShouldReturnSeededHierarchy() {
		List<ResourceVO> roots = this.resourceQueryService.tree();

		assertThat(roots).extracting(ResourceVO::getId).contains(1000L);
		ResourceVO systemDir = roots.stream().filter(vo -> vo.getId() == 1000L).findFirst().orElseThrow();
		assertThat(systemDir.getChildren())
			.extracting(ResourceVO::getId)
			.contains(1100L, 1200L, 1300L, 1400L, 1500L, 1600L, 1700L);
	}

	@Test
	@DisplayName("新建：父节点必须是目录或菜单；编码唯一")
	void createShouldValidateParentAndCode() {
		ResourceCreateCmd underButton = cmd(1101L, "BUTTON", "T", "it:btn:bad");
		assertThatThrownBy(() -> this.resourceCommandService.create(underButton))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());

		ResourceCreateCmd ok = cmd(1200L, "BUTTON", "T", "it:btn:ok");
		long id = this.resourceCommandService.create(ok);
		assertThat(id).isPositive();

		assertThatThrownBy(() -> this.resourceCommandService.create(cmd(1200L, "BUTTON", "T", "it:btn:ok")))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.CONFLICT.getCode());
	}

	@Test
	@DisplayName("可见菜单必须具备合法路由与组件路径")
	void visibleMenuMustHaveAValidPageTarget() {
		ResourceCreateCmd missingRoute = cmd(1000L, "MENU", "T", "it:menu:missing-route");
		missingRoute.setVisible(true);
		assertThatThrownBy(() -> this.resourceCommandService.create(missingRoute))
				.isInstanceOf(ServiceException.class)
				.extracting(failure -> ((ServiceException) failure).getCode())
				.isEqualTo(ErrorCode.PARAM_INVALID.getCode());

		ResourceCreateCmd missingComponent = cmd(1000L, "MENU", "T", "it:menu:missing-component");
		missingComponent.setVisible(true);
		missingComponent.setRoutePath("/it/menu");
		assertThatThrownBy(() -> this.resourceCommandService.create(missingComponent))
				.isInstanceOf(ServiceException.class);

		ResourceCreateCmd invalidComponent = cmd(1000L, "MENU", "T", "it:menu:invalid-component");
		invalidComponent.setVisible(true);
		invalidComponent.setRoutePath("/it/menu-invalid");
		invalidComponent.setComponent("../outside");
		assertThatThrownBy(() -> this.resourceCommandService.create(invalidComponent))
				.isInstanceOf(ServiceException.class);
	}

	@Test
	@DisplayName("活跃可见菜单路由归一化后唯一")
	void activeVisibleMenuRoutesMustBeUnique() {
		ResourceCreateCmd first = cmd(1000L, "MENU", "T", "it:menu:route-first");
		first.setVisible(true);
		first.setRoutePath("/IT/MENU-ROUTE/");
		first.setComponent("system/user/index");
		this.resourceCommandService.create(first);

		ResourceCreateCmd duplicate = cmd(1000L, "MENU", "T", "it:menu:route-second");
		duplicate.setVisible(true);
		duplicate.setRoutePath("/it/menu-route");
		duplicate.setComponent("system/role/index");
		assertThatThrownBy(() -> this.resourceCommandService.create(duplicate))
				.isInstanceOf(ServiceException.class)
				.extracting(failure -> ((ServiceException) failure).getCode())
				.isEqualTo(ErrorCode.CONFLICT.getCode());
	}

	@Test
	@DisplayName("资源更新和删除拒绝过期版本")
	void staleResourceUpdatesAndDeletesAreRejected() {
		long id = this.resourceCommandService.create(cmd(1200L, "BUTTON", "T", "it:btn:revision"));
		ResourceUpdateCmd first = new ResourceUpdateCmd();
		first.setId(id);
		first.setResourceName("第一次更新");
		first.setPerms("it:btn:revision");
		first.setSortNo(1);
		first.setVisible(true);
		first.setStatus("ACTIVE");
		first.setExpectedRevision("0");
		this.resourceCommandService.update(first);

		ResourceUpdateCmd stale = new ResourceUpdateCmd();
		stale.setId(id);
		stale.setResourceName("过期更新");
		stale.setPerms("it:btn:revision");
		stale.setSortNo(2);
		stale.setVisible(true);
		stale.setStatus("ACTIVE");
		stale.setExpectedRevision("0");
		assertThatThrownBy(() -> this.resourceCommandService.update(stale))
				.isInstanceOf(ServiceException.class)
				.extracting(failure -> ((ServiceException) failure).getCode())
				.isEqualTo(ErrorCode.CONFLICT.getCode());
		assertThatThrownBy(() -> this.resourceCommandService.delete(id, "0"))
				.isInstanceOf(ServiceException.class)
				.extracting(failure -> ((ServiceException) failure).getCode())
				.isEqualTo(ErrorCode.CONFLICT.getCode());
	}

	@Test
	@DisplayName("资源更新和删除必须显式携带版本")
	void resourceMutationsRequireExpectedRevision() {
		long id = this.resourceCommandService.create(cmd(1200L, "BUTTON", "T", "it:btn:required-revision"));
		ResourceUpdateCmd missing = new ResourceUpdateCmd();
		missing.setId(id);
		missing.setResourceName("缺少版本");
		missing.setPerms("it:btn:required-revision");
		missing.setSortNo(1);
		missing.setVisible(true);
		missing.setStatus("ACTIVE");

		assertThatThrownBy(() -> this.resourceCommandService.update(missing))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.PARAM_INVALID.getCode());
		assertThatThrownBy(() -> this.resourceCommandService.delete(id, null))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.PARAM_INVALID.getCode());
	}

	@Test
	@DisplayName("删除父资源与创建子节点串行，不能留下孤儿")
	void childCreationAndParentDeletionUseTheSameLock() throws Exception {
		ResourceCreateCmd menu = cmd(1000L, "MENU", "T", "it:menu:lock-parent");
		menu.setVisible(true);
		menu.setRoutePath("/it/menu/lock-parent");
		menu.setComponent("system/menu/index");
		long parentId = this.resourceCommandService.create(menu);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);

		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<?> deletion = executor.submit(() -> new TransactionTemplate(this.transactions)
				.executeWithoutResult(status -> {
					this.resourceGateway.findByIdForUpdate(parentId).orElseThrow();
					locked.countDown();
					try {
						release.await();
					}
					catch (InterruptedException failure) {
						Thread.currentThread().interrupt();
						throw new IllegalStateException(failure);
					}
					this.resourceCommandService.delete(parentId, "0");
				}));
			assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

			Future<?> creation = executor.submit(() -> this.resourceCommandService
				.create(cmd(parentId, "BUTTON", "T", "it:btn:lock-child")));
			try {
				assertThatThrownBy(() -> creation.get(100, TimeUnit.MILLISECONDS))
					.isInstanceOf(TimeoutException.class);
			}
			finally {
				release.countDown();
			}
			deletion.get(10, TimeUnit.SECONDS);
			assertThatThrownBy(creation::get).hasRootCauseInstanceOf(ServiceException.class)
				.hasStackTraceContaining("父节点不存在");
		}

		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_resource where parent_id = ?", Long.class, parentId)).isZero();
	}

	@Test
	@DisplayName("权限池引用写入与资源删除串行，不能留下悬空授权")
	void poolGrantAndResourceDeletionUseTheSameLock() throws Exception {
		long resourceId = this.resourceCommandService.create(cmd(1200L, "BUTTON", "T", "it:btn:lock-grant"));
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);

		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<?> deletion = executor.submit(() -> new TransactionTemplate(this.transactions)
				.executeWithoutResult(status -> {
					this.resourceGateway.findByIdForUpdate(resourceId).orElseThrow();
					locked.countDown();
					try {
						release.await();
					}
					catch (InterruptedException failure) {
						Thread.currentThread().interrupt();
						throw new IllegalStateException(failure);
					}
					this.resourceCommandService.delete(resourceId, "0");
				}));
			assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

			Future<?> grant = executor.submit(() -> this.tenantResourceService.grant(9001L, List.of(resourceId)));
			try {
				assertThatThrownBy(() -> grant.get(100, TimeUnit.MILLISECONDS))
					.isInstanceOf(TimeoutException.class);
			}
			finally {
				release.countDown();
			}
			deletion.get(10, TimeUnit.SECONDS);
			assertThatThrownBy(grant::get).hasRootCauseInstanceOf(ServiceException.class)
				.hasStackTraceContaining("资源不存在");
		}

		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_tenant_resource where resource_id = ?", Long.class, resourceId)).isZero();
	}

	@Test
	@DisplayName("删除防线：有子节点或被角色引用都拒绝；叶子可删且清理关系")
	void deleteShouldRespectChildrenAndReferences() {
		assertThatThrownBy(() -> this.resourceCommandService.delete(1000L, revisionOf(1000L)))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("子节点");

		this.jdbcTemplate.update("insert into lx_sys_role_resource (role_id, resource_id) values (1, 1101)");
		assertThatThrownBy(() -> this.resourceCommandService.delete(1101L, revisionOf(1101L)))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("角色授权引用");

		long leafId = this.resourceCommandService.create(cmd(1200L, "BUTTON", "T", "it:btn:leaf"));
		this.resourceCommandService.delete(leafId, revisionOf(leafId));

		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_resource where id = ?", Long.class, leafId)).isZero();
		assertThat(flattenIds(this.resourceQueryService.tree())).doesNotContain(leafId);
	}

	@Test
	@DisplayName("权限池：勾选菜单写时展开；平台专属资源不能授给企业租户")
	void poolGrantShouldExpandAndRejectPlatformOnly() {
		long versionBefore = tenantVersion(9001L);

		int size = this.tenantResourceService.grant(9001L, List.of(1200L));

		assertThat(size).isEqualTo(USER_MENU_CLOSURE.size());
		assertThat(this.tenantResourceService.poolResourceIds(9001L))
			.containsExactlyInAnyOrderElementsOf(USER_MENU_CLOSURE);
		assertThat(tenantVersion(9001L)).isEqualTo(versionBefore + 1);

		assertThatThrownBy(() -> this.tenantResourceService.grant(9001L, List.of(1100L)))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("平台专属");
	}

	@Test
	@DisplayName("导航树：企业租户 = JWT 权限 ∩ 权限池 ∩ scope=T")
	void navShouldFilterByAuthoritiesAndPool() {
		this.tenantResourceService.grant(9001L, List.of(1200L));

		List<ResourceVO> nav = navAs(TENANT_A, "system:user:list");
		assertThat(nav).hasSize(1);
		assertThat(nav.get(0).getId()).isEqualTo(1000L);
		assertThat(nav.get(0).getChildren())
			.extracting(ResourceVO::getId)
			.containsExactly(1200L);

		// 有权限但不在池子里的菜单不可见（角色管理）
		assertThat(navAs(TENANT_A, "system:user:list", "system:role:list").get(0).getChildren())
			.extracting(ResourceVO::getId)
			.containsExactly(1200L);

		// 没有任何权限：空导航，连 DIR 也不返回
		assertThat(navAs(TENANT_A)).isEmpty();
		// 只有平台专属菜单权限（scope=P）的企业用户也看不到
		assertThat(navAs(TENANT_A, "system:tenant:list")).isEmpty();
	}

	@Test
	@DisplayName("导航树：visible=false 的菜单与目录不进入导航")
	void navShouldRespectVisibleFlag() {
		try {
			this.jdbcTemplate.update("update lx_sys_resource set visible = false where id = 1100");
			assertThat(navAs(PLATFORM, "system:tenant:list")).isEmpty();

			List<ResourceVO> nav = navAs(PLATFORM, "system:tenant:list", "system:user:list");
			assertThat(nav).hasSize(1);
			assertThat(flattenIds(nav)).contains(1000L, 1200L).doesNotContain(1100L);

			// 隐藏目录后，其下仍为 visible=true 的菜单不能作为孤儿节点回到导航
			this.jdbcTemplate.update("update lx_sys_resource set visible = false where id = 1000");
			assertThat(navAs(PLATFORM, "system:user:list")).isEmpty();
		}
		finally {
			this.jdbcTemplate.update("update lx_sys_resource set visible = true where id in (1000, 1100)");
		}
	}

	@Test
	@DisplayName("导航树：平台租户不受权限池限制，可见平台专属菜单")
	void platformTenantNavShouldSeePlatformMenus() {
		List<ResourceVO> nav = navAs(PLATFORM, "system:tenant:list");

		assertThat(nav).hasSize(1);
		assertThat(nav.get(0).getChildren())
			.extracting(ResourceVO::getId)
			.containsExactly(1100L);
	}

	private List<ResourceVO> navAs(LxTenant tenant, String... authorities) {
		SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
			"10001", "n/a",
			Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList()));
		try {
			return TenantContextHolder.callWith(tenant, this.resourceQueryService::nav);
		}
		finally {
			SecurityContextHolder.clearContext();
		}
	}

	private long tenantVersion(long tenantId) {
		return this.jdbcTemplate.queryForObject(
			"select session_version from lx_sys_tenant where id = ?", Long.class, tenantId);
	}

	private String revisionOf(long resourceId) {
		return this.jdbcTemplate.queryForObject("select revision from lx_sys_resource where id = ?",
			String.class, resourceId).toString();
	}

	private void ensureTenant(long id, String code, String type) {
		this.jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name, tenant_type) "
				+ "values (?, ?, ?, ?) on conflict (id) do update set tenant_type = excluded.tenant_type",
			id, code, code, type);
	}
}
