package com.lucidx.system.app;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.app.dto.ProductPackageCreateCmd;
import com.lucidx.system.app.dto.ProductPackageImpactCmd;
import com.lucidx.system.app.dto.ProductPackagePageQuery;
import com.lucidx.system.app.dto.ProductPackageUpdateCmd;
import com.lucidx.system.app.dto.ResourceCreateCmd;
import com.lucidx.system.app.dto.TenantPackageBindCmd;
import com.lucidx.system.app.service.ProductPackageCommandService;
import com.lucidx.system.app.service.ProductPackageQueryService;
import com.lucidx.system.app.service.ResourceCommandService;
import com.lucidx.system.app.service.TenantPackageService;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.service.TenantResourceService;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import com.lucidx.system.app.vo.ProductPackageVO;
import com.lucidx.system.app.vo.TenantPackageConfigVO;
import com.lucidx.system.app.vo.TenantPackagePreviewVO;
import com.lucidx.system.app.vo.TenantVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * 产品包 + 租户套餐 + 权限池 + 角色授权收敛端到端验收。
 */
@DisplayName("产品包与租户套餐端到端")
@Import(PolicySnapshotIntegrationTest.SqlMeasurement.class)
class ProductPackageServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final Logger log = LoggerFactory.getLogger(ProductPackageServiceIntegrationTest.class);

	/**
	 * 用户菜单闭包：1 MENU + 5 BUTTON + 10 API
	 */
	private static final Set<Long> USER_CLOSURE =
		Set.of(1200L, 1201L, 1202L, 1203L, 1204L, 1205L, 1810L, 1811L, 1812L, 1813L, 1814L, 1815L, 1816L,
			1917L, 1918L, 1919L, 1206L, 1207L, 1208L, 1209L, 1210L, 1211L, 1212L, 1920L, 1921L);

	/**
	 * 角色菜单闭包：1 MENU + 4 BUTTON + 7 API
	 */
	private static final Set<Long> ROLE_CLOSURE =
		Set.of(1300L, 1301L, 1302L, 1303L, 1304L, 1820L, 1821L, 1822L, 1823L, 1824L, 1825L, 1826L);

	/**
	 * 字典菜单闭包：1 MENU + 3 BUTTON + 13 API
	 */
	private static final Set<Long> DICT_CLOSURE = Set.of(
		1500L, 1501L, 1502L, 1503L,
		1840L, 1841L, 1842L, 1843L, 1844L, 1845L, 1846L, 1847L, 1848L, 1849L, 1850L, 1851L, 1852L);

	private final ProductPackageCommandService productPackageCommandService;

	private final ProductPackageQueryService productPackageQueryService;

	private final TenantPackageService tenantPackageService;

	private final TenantResourceService tenantResourceService;

	private final TenantQueryService tenantQueryService;

	private final ResourceCommandService resourceCommandService;

	private final PlatformTransactionManager transactions;

	private final PolicySnapshotIntegrationTest.Statements statements;

	@Autowired
	ProductPackageServiceIntegrationTest(
		JdbcTemplate jdbcTemplate,
		ProductPackageCommandService productPackageCommandService,
		ProductPackageQueryService productPackageQueryService,
		TenantPackageService tenantPackageService,
		TenantResourceService tenantResourceService,
		TenantQueryService tenantQueryService,
		ResourceCommandService resourceCommandService,
		PlatformTransactionManager transactions,
		PolicySnapshotIntegrationTest.Statements statements
	) {
		super(jdbcTemplate);
		this.productPackageCommandService = productPackageCommandService;
		this.productPackageQueryService = productPackageQueryService;
		this.tenantPackageService = tenantPackageService;
		this.tenantResourceService = tenantResourceService;
		this.tenantQueryService = tenantQueryService;
		this.resourceCommandService = resourceCommandService;
		this.transactions = transactions;
		this.statements = statements;
	}

	private static TenantPackageBindCmd bindCmd(Long packageId) {
		TenantPackageBindCmd cmd = new TenantPackageBindCmd();
		cmd.setPackageId(packageId);
		return cmd;
	}

	private static Set<Long> union(Set<Long> first, Set<Long> second) {
		Set<Long> result = new HashSet<>(first);
		result.addAll(second);
		return result;
	}

	@BeforeEach
	void setUp() {
		this.jdbcTemplate.execute("truncate table lx_sys_product_package_resource");
		this.jdbcTemplate.execute("truncate table lx_sys_product_package");
		this.jdbcTemplate.execute("truncate table lx_sys_user_role");
		this.jdbcTemplate.execute("truncate table lx_sys_role_resource");
		this.jdbcTemplate
				.execute("truncate table lx_sys_role_scope_organization, lx_sys_role_scope_department, lx_sys_role");
		this.jdbcTemplate.execute("truncate table lx_sys_tenant_resource");
		ensureTenant(1L, "platform", "平台租户", "PLATFORM");
		ensureTenant(9401L, "pkg-tenant-a", "租户A", "ENTERPRISE");
		ensureTenant(9402L, "pkg-tenant-b", "租户B", "ENTERPRISE");
	}

	@Test
	@DisplayName("新建：DIR/MENU/BUTTON/API 均可勾选并持久化为显式快照，平台专属资源被拒绝")
	void createShouldPersistExactTenantScopeSelectionAndRejectPlatformOnly() {
		long packageId = createPackage("all_tenant_plan", "企业全能版",
			List.of(1000L, 1200L, 1201L, 1810L));

		ProductPackageVO detail = this.productPackageQueryService.detail(packageId);
		assertThat(detail.getResourceIds()).containsExactly(1000L, 1200L, 1201L, 1810L);
		assertThat(detail.getTotalResourceCount()).isEqualTo(4);
		assertThat(detail.getMenuCount()).isEqualTo(2);
		assertThat(detail.getButtonCount()).isEqualTo(1);
		assertThat(detail.getApiCount()).isEqualTo(1);

		// 单独勾选按钮 / 接口也允许（不强制级联父菜单）
		long buttonOnlyPackage = createPackage("button_only_plan", "按钮版", List.of(1201L));
		assertThat(this.productPackageQueryService.detail(buttonOnlyPackage).getResourceIds())
			.containsExactly(1201L);

		assertThatThrownBy(() -> createPackage("bad_platform", "含平台专属", List.of(1100L)))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("平台专属");
		assertThatThrownBy(() -> createPackage("bad_platform_btn", "含平台按钮", List.of(1101L)))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("平台专属");
		assertThatThrownBy(() -> createPackage("bad_unknown", "不存在资源", List.of(999999L)))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("不存在");
		assertThatThrownBy(() -> createPackage("all_tenant_plan", "重名编码", List.of(1200L)))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.CONFLICT.getCode());
		assertThatThrownBy(() -> createPackage("another_code", "企业全能版", List.of(1200L)))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.CONFLICT.getCode());
	}

	@Test
	void pageHonorsWhitelistedPackageSorting() {
		createPackage("alpha_plan", "首位套餐", List.of(1200L));
		createPackage("zulu_plan", "末位套餐", List.of(1200L));
		ProductPackagePageQuery query = new ProductPackagePageQuery();
		query.setOrderBy("package_code");
		query.setOrderDirection("ASC");
		assertThat(this.productPackageQueryService.page(query).records())
			.extracting(ProductPackageVO::getPackageCode)
			.containsExactly("alpha_plan", "zulu_plan");
	}

	@Test
	void failureInALaterBatchRollsBackEarlierGrantsSessionsAndProductChanges() {
		long id = createPackage("rollback_batch", "事务前", List.of(1200L));
		try {
			// 末批让 PostgreSQL 拒绝越界的版本更新，验证前一批已经执行的回收同样回滚。
			this.jdbcTemplate.update("""
				insert into lx_sys_tenant(id,tenant_code,tenant_name,package_id,session_version)
				select 893000+n,'rollback-'||n,'回滚企业'||n,?,case when n=129 then ? else 0 end
				from generate_series(1,129) n
				""", id, Long.MAX_VALUE);
			this.jdbcTemplate.update("""
				insert into lx_sys_tenant_resource(tenant_id,resource_id,grant_source)
				select 893000+n,1200,'PACKAGE' from generate_series(1,129) n
				""");
			insertRole(894001L, 893001L);
			insertRoleResources(894001L, Set.of(1200L));
			ProductPackageUpdateCmd change = update(id, "不能部分更新", List.of(1300L));
			change.setExpectedRevision(this.productPackageQueryService.detail(id).getRevision());
			change.setExpectedImpact(this.productPackageQueryService.previewImpact(preview(id, List.of(1300L))));
			assertThatThrownBy(() -> this.productPackageCommandService.update(change))
				.hasRootCauseInstanceOf(java.sql.SQLException.class);
			assertThat(this.productPackageQueryService.detail(id).getPackageName()).isEqualTo("事务前");
			assertThat(this.productPackageQueryService.detail(id).getResourceIds()).containsExactly(1200L);
			assertThat(tenantVersion(893001L)).isZero();
			assertThat(tenantVersion(893129L)).isEqualTo(Long.MAX_VALUE);
			assertThat(this.tenantResourceService.poolResourceIds(893001L)).containsExactly(1200L);
			assertThat(this.tenantResourceService.poolResourceIds(893129L)).containsExactly(1200L);
			assertThat(roleResourceIds(894001L)).containsExactly(1200L);
		}
		finally {
			this.jdbcTemplate.update("delete from lx_sys_role_resource where role_id=894001");
			this.jdbcTemplate.update("delete from lx_sys_role where id=894001");
			this.jdbcTemplate.update("delete from lx_sys_tenant_resource where tenant_id between 893001 and 893129");
			this.jdbcTemplate.update("delete from lx_sys_tenant where id between 893001 and 893129");
		}
	}

	@Test
	void metadataOnlyPreservesSessionsAndRejectsIncompleteOrInconsistentConfirmation() {
		long id = createPackage("details_only", "资料版", List.of(1200L));
		this.tenantPackageService.bind(9401L, bindCmd(id));
		long version = tenantVersion(9401L);
		ProductPackageUpdateCmd change = update(id, "资料版更名", List.of(1200L));
		change.setExpectedRevision(this.productPackageQueryService.detail(id).getRevision());
		assertThatThrownBy(() -> this.productPackageCommandService.update(change))
			.isInstanceOfSatisfying(ServiceException.class,
				error -> assertThat(error.getCode()).isEqualTo(ErrorCode.PARAM_INVALID.getCode()));
		ProductPackageImpactVO impact = this.productPackageQueryService.previewImpact(preview(id, List.of(1200L)));
		assertThat(impact.isChanged()).isFalse();
		change.setExpectedImpact(impact);
		impact.setAffectedTenants(8L);
		assertThatThrownBy(() -> this.productPackageCommandService.update(change)).isInstanceOf(ServiceException.class);
		impact.setAffectedTenants(0L);
		assertThat(this.productPackageCommandService.update(change)).isEqualTo(impact);
		assertThat(tenantVersion(9401L)).isEqualTo(version);
		assertThat(this.productPackageQueryService.detail(id).getPackageName()).isEqualTo("资料版更名");
	}

	@Test
	void synchronizesAcrossBatchBoundaryWithoutDroppingManualGrantsOrInvalidatingUnaffectedTenants() {
		long id = createPackage("bulk", "批量同步", List.of(1200L));
		try {
			this.jdbcTemplate.update("""
				insert into lx_sys_tenant(id,tenant_code,tenant_name,package_id)
				select 891000+n,'bulk-'||n,'批量企业'||n,? from generate_series(1,129) n
				""", id);
			this.jdbcTemplate.update("""
				insert into lx_sys_role(id,tenant_id,role_code,role_name)
				select 892000+n,891000+n,'STAFF','成员' from generate_series(1,129) n
				""");
			this.jdbcTemplate.update("""
				insert into lx_sys_role_resource(role_id,resource_id)
				select 892000+n,1200 from generate_series(1,129) n
				""");
			this.jdbcTemplate.update("""
				insert into lx_sys_tenant_resource(tenant_id,resource_id,grant_source)
				select 891000+n,1200,case when n in (1,129) then 'MANUAL' else 'PACKAGE' end
				from generate_series(1,129) n
				""");
			this.jdbcTemplate.update("""
				insert into lx_sys_tenant_resource(tenant_id,resource_id,grant_source)
				values (891001,1300,'MANUAL'),(891129,1300,'MANUAL')
				""");
			ProductPackageImpactVO impact = this.productPackageQueryService.previewImpact(preview(id, List.of(1300L)));
			assertThat(impact.getAffectedTenants()).isEqualTo(129);
			assertThat(impact.getRoleGrantsToRevoke()).isEqualTo(127);
			assertThat(impact.getRolesAffected()).isEqualTo(127);
			assertThat(impact.getSessionInvalidatedTenants()).isEqualTo(127);
			ProductPackageUpdateCmd change = update(id, "已变更", List.of(1300L));
			change.setExpectedRevision(this.productPackageQueryService.detail(id).getRevision());
			change.setExpectedImpact(impact);
			assertThat(this.productPackageCommandService.update(change)).isEqualTo(impact);
			assertThat(tenantVersion(891001L)).isZero();
			assertThat(tenantVersion(891129L)).isZero();
			assertThat(tenantVersion(891128L)).isOne();
			assertThat(roleResourceIds(892129L)).containsExactly(1200L);
			assertThat(roleResourceIds(892128L)).isEmpty();
			assertThat(sourceCount(891129L, "MANUAL")).isEqualTo(2);
			assertThat(this.jdbcTemplate.queryForObject("""
				select count(*) from lx_sys_tenant_resource
				where tenant_id between 891001 and 891129 and resource_id=1300
				""", Long.class)).isEqualTo(129);
		}
		finally {
			this.jdbcTemplate.update("delete from lx_sys_role_resource where role_id between 892001 and 892129");
			this.jdbcTemplate.update("delete from lx_sys_role where tenant_id between 891001 and 891129");
			this.jdbcTemplate.update("delete from lx_sys_tenant_resource where tenant_id between 891001 and 891129");
			this.jdbcTemplate.update("delete from lx_sys_tenant where id between 891001 and 891129");
		}
	}

	@Test
	void subscriberListFiltersOnlyTheRequestedPackageAndDeletionChecksItsRevision() {
		long first = createPackage("sub_first", "订阅甲", List.of(1200L));
		long second = createPackage("sub_second", "订阅乙", List.of(1300L));
		this.tenantPackageService.bind(9401L, bindCmd(first));
		this.tenantPackageService.bind(9402L, bindCmd(second));
		ProductPackagePageQuery query = new ProductPackagePageQuery();
		query.setKeyword(" PKG-tenant ");
		assertThat(this.productPackageQueryService.subscribers(first, query).records()).singleElement()
			.satisfies(item -> assertThat(item.tenantCode()).isEqualTo("pkg-tenant-a"));
		query.setKeyword("租户B");
		assertThat(this.productPackageQueryService.subscribers(first, query).total()).isZero();
		this.tenantPackageService.bind(9401L, bindCmd(null));
		String revision = this.productPackageQueryService.detail(first).getRevision();
		this.productPackageCommandService.update(update(first, "更新过的甲", List.of(1200L)));
		assertThatThrownBy(() -> this.productPackageCommandService.delete(first, revision))
			.isInstanceOf(ServiceException.class).hasMessageContaining("重新加载");
		this.productPackageCommandService.delete(first, this.productPackageQueryService.detail(first).getRevision());
		assertThatThrownBy(() -> this.productPackageQueryService.detail(first)).isInstanceOf(ServiceException.class);
	}

	@Test
	void pageAndImpactReadCostDoNotGrowForEachPackageOrSubscriberInABatch() {
		long id = createPackage("meter", "查询计划", List.of(1200L));
		this.tenantPackageService.bind(9401L, bindCmd(id));
		ProductPackagePageQuery page = new ProductPackagePageQuery();
		ProductPackageImpactCmd check = preview(id, List.of(1300L));
		int one = this.statements.count(() -> this.productPackageQueryService.page(page));
		int onePreview = this.statements.count(() -> this.productPackageQueryService.previewImpact(check));
		try {
			for (int index = 1; index <= 9; index++) {
				createPackage("meter_" + index, "计量套餐" + index, List.of(1200L));
				ensureTenant(880000L + index, "meter-" + index, "计量企业" + index, "ENTERPRISE");
				this.tenantPackageService.bind(880000L + index, bindCmd(id));
			}
			int ten = this.statements.count(() ->
				assertThat(this.productPackageQueryService.page(page).records()).hasSize(10));
			int tenPreview = this.statements.count(() ->
				assertThat(this.productPackageQueryService.previewImpact(check).getAffectedTenants()).isEqualTo(10));
			log.info("PACKAGE_SQL page1={} page10={} preview1={} preview10={}", one, ten, onePreview, tenPreview);
			assertThat(ten).isEqualTo(one);
			assertThat(tenPreview).isEqualTo(onePreview);
		}
		finally {
			this.jdbcTemplate.update("delete from lx_sys_tenant_resource where tenant_id between 880001 and 880009");
			this.jdbcTemplate.update("delete from lx_sys_tenant where id between 880001 and 880009");
		}
	}

	@Test
	void filtersLiteralKeywordsAndBindingStatusBeforeCountingAndPaging() {
		long id = createPackage("plan_a", "增长 50% A&B", List.of(1200L, 1201L, 1810L));
		createPackage("planxa", "另一个套餐", List.of(1300L));
		this.tenantPackageService.bind(9401L, bindCmd(id));
		this.tenantPackageService.bind(9402L, bindCmd(id));
		ProductPackagePageQuery query = new ProductPackagePageQuery();
		query.setPageSize(1);
		for (String keyword : List.of(" PLAN_A ", "_", "%", "A&B")) {
			query.setKeyword(keyword);
			assertThat(this.productPackageQueryService.page(query).total()).as(keyword).isOne();
		}
		query.setKeyword(null);
		query.setBinding("BOUND");
		assertThat(this.productPackageQueryService.page(query).total()).isOne();
		ProductPackageVO item = this.productPackageQueryService.page(query).records().getFirst();
		assertThat(item.getPackageCode()).isEqualTo("plan_a");
		assertThat(item.getTenantCount()).isEqualTo(2);
		assertThat(item.getResourceIds()).containsExactly(1200L, 1201L, 1810L);
		assertThat(item.getRevision()).isNotBlank().isEqualTo(this.productPackageQueryService.detail(id).getRevision());
		query.setBinding("UNBOUND");
		assertThat(this.productPackageQueryService.page(query).records().getFirst().getPackageCode())
			.isEqualTo("planxa");
	}

	@Test
	void staleProfileAndPreviewCannotOverwriteAnotherOperatorsChanges() {
		long id = createPackage("original", "原套餐", List.of(1200L));
		ProductPackageVO original = this.productPackageQueryService.detail(id);
		ProductPackageUpdateCmd first = update(id, "已改名", List.of(1200L));
		ProductPackageImpactCmd check = preview(id, List.of(1200L));
		check.setExpectedRevision(original.getRevision());
		first.setExpectedRevision(original.getRevision());
		first.setExpectedImpact(this.productPackageQueryService.previewImpact(check));
		this.productPackageCommandService.update(first);
		assertThatThrownBy(() -> this.productPackageQueryService.previewImpact(check))
			.isInstanceOf(ServiceException.class);
		first.setPackageName("过期窗口");
		assertThatThrownBy(() -> this.productPackageCommandService.update(first))
			.isInstanceOfSatisfying(ServiceException.class,
				ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));
		assertThat(this.productPackageQueryService.detail(id).getPackageName()).isEqualTo("已改名");
	}

	@Test
	void replacementOfAnAffectedTenantWithTheSameCountsRequiresNewConfirmation() {
		long id = createPackage("base_plan", "基础计划", List.of(1200L));
		this.tenantPackageService.bind(9401L, bindCmd(id));
		ProductPackageUpdateCmd change = update(id, "基础计划", List.of(1300L));
		change.setExpectedRevision(this.productPackageQueryService.detail(id).getRevision());
		change.setExpectedImpact(this.productPackageQueryService.previewImpact(preview(id, change.getResourceIds())));
		this.tenantPackageService.bind(9401L, bindCmd(null));
		this.tenantPackageService.bind(9402L, bindCmd(id));
		long version = tenantVersion(9402L);
		assertThatThrownBy(() -> this.productPackageCommandService.update(change))
			.isInstanceOfSatisfying(ServiceException.class,
				ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));
		assertThat(tenantVersion(9402L)).isEqualTo(version);
		assertThat(this.tenantResourceService.poolResourceIds(9402L)).containsExactly(1200L);
		assertThat(this.productPackageQueryService.detail(id).getResourceIds()).containsExactly(1200L);
	}

	@Test
	void disabledResourcesCannotBeAddedAndPlatformBranchesStayOutsideThePackage() {
		long id = createPackage("keep", "保留旧授权", List.of(1201L));
		try {
			this.jdbcTemplate.update("update lx_sys_resource set status = 'DISABLED' where id = 1201");
			this.jdbcTemplate.update("""
				insert into lx_sys_resource (id,parent_id,resource_type,scope,resource_code,resource_name)
				values (765432,1100,'BUTTON','T','test:platform:child','平台目录子项')
				""");
			assertThatThrownBy(() -> createPackage("bad", "不能新增停用", List.of(1201L)))
				.isInstanceOf(ServiceException.class);
			assertThatThrownBy(() -> createPackage("bad_branch", "不能增加平台子项", List.of(765432L)))
				.isInstanceOf(ServiceException.class);
			this.productPackageCommandService.update(update(id, "改名保留原项", List.of(1201L)));
			assertThat(this.productPackageQueryService.detail(id).getResourceIds()).containsExactly(1201L);
			this.productPackageCommandService.update(update(id, "移除旧项", List.of(1200L)));
			assertThatThrownBy(() -> this.productPackageCommandService.update(update(id, "不能加回", List.of(1201L))))
				.isInstanceOf(ServiceException.class);
		}
		finally {
			this.jdbcTemplate.update("update lx_sys_resource set status = 'ACTIVE' where id = 1201");
			this.jdbcTemplate.update("delete from lx_sys_resource where id=765432");
		}
	}

	private static ProductPackageImpactCmd preview(long id, List<Long> selected) {
		ProductPackageImpactCmd input = new ProductPackageImpactCmd();
		input.setPackageId(id);
		input.setResourceIds(selected);
		return input;
	}

	private static ProductPackageUpdateCmd update(long id, String name, List<Long> selected) {
		ProductPackageUpdateCmd input = new ProductPackageUpdateCmd();
		input.setId(id);
		input.setPackageName(name);
		input.setResourceIds(selected);
		return input;
	}

	@Test
	void concurrentPackageEditCannotOverwriteThePoolOfATenantThatSwitchedPlans() throws Exception {
		long original = createPackage("original", "初始套餐", List.of(1200L));
		long replacement = createPackage("replacement", "变更套餐", List.of(1300L));
		this.tenantPackageService.bind(9401L, bindCmd(original));
		ProductPackageUpdateCmd edit = new ProductPackageUpdateCmd();
		edit.setId(original);
		edit.setPackageName("已调整套餐");
		edit.setResourceIds(List.of(1500L));
		try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
			Future<ProductPackageImpactVO> update = new TransactionTemplate(this.transactions).execute(status -> {
				this.tenantPackageService.bind(9401L, bindCmd(replacement));
				Future<ProductPackageImpactVO> task = executor.submit(
					() -> this.productPackageCommandService.update(edit));
				// 等待另一事务读到旧绑定并开始等锁，再提交本次换包。
				await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until(() ->
					this.jdbcTemplate.queryForObject("""
						select exists (select 1 from pg_locks
						where not granted and pg_backend_pid() = any(pg_blocking_pids(pid)))
						""", Boolean.class));
				return task;
			});
			assertThat(update.get(10, TimeUnit.SECONDS).getAffectedTenants()).isZero();
		}
		TenantPackageConfigVO saved = this.tenantPackageService.config(9401L);
		assertThat(saved.getPackageId()).isEqualTo(replacement);
		assertThat(saved.getEffectiveResourceIds()).containsExactly(1300L);
		assertThat(this.productPackageQueryService.detail(original).getResourceIds()).containsExactly(1500L);
	}

	@Test
	void explicitPreviewPreventsStalePackageResourcesFromBeingGranted() {
		long packageId = createPackage("planned", "最初权限", List.of(1200L));
		TenantPackageBindCmd bind = bindCmd(packageId);
		bind.setExpectedPreview(this.tenantPackageService.preview(9401L, bind));
		ProductPackageUpdateCmd update = new ProductPackageUpdateCmd();
		update.setId(packageId);
		update.setPackageName("最初权限");
		update.setResourceIds(List.of(1200L, 1201L));
		this.productPackageCommandService.update(update);
		assertThatThrownBy(() -> this.tenantPackageService.bind(9401L, bind))
			.isInstanceOfSatisfying(ServiceException.class,
				error -> assertThat(error.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));
		assertThat(this.tenantPackageService.config(9401L).getPackageId()).isNull();
		assertThat(this.tenantResourceService.poolResourceIds(9401L)).isEmpty();
		bind.setExpectedPreview(this.tenantPackageService.preview(9401L, bind));
		this.tenantPackageService.bind(9401L, bind);
		assertThat(this.tenantResourceService.poolResourceIds(9401L)).containsExactlyInAnyOrder(1200L, 1201L);
	}

	@Test
	void clearingMustUseThePreviewedSourceEvenIfAnotherPackageHasTheSameGrants() {
		long first = createPackage("first_plan", "同权限甲", List.of(1200L));
		long next = createPackage("other_plan", "同权限乙", List.of(1200L));
		this.tenantPackageService.bind(9401L, bindCmd(first));
		TenantPackageBindCmd clear = bindCmd(null);
		clear.setExpectedPreview(this.tenantPackageService.preview(9401L, clear));
		long version = tenantVersion(9401L);
		this.tenantPackageService.bind(9401L, bindCmd(next));
		assertThatThrownBy(() -> this.tenantPackageService.bind(9401L, clear))
			.isInstanceOf(ServiceException.class);
		assertThat(this.tenantPackageService.config(9401L).getPackageId()).isEqualTo(next);
		assertThat(tenantVersion(9401L)).isEqualTo(version);
	}

	@Test
	void incompleteRequestsCannotClearAnExistingPackageOrTargetThePlatform() {
		long packageId = createPackage("safe_plan", "保留企业套餐", List.of(1200L));
		this.tenantPackageService.bind(9401L, bindCmd(packageId));
		assertThatThrownBy(() -> this.tenantPackageService.bind(9401L, new TenantPackageBindCmd()))
			.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> this.tenantPackageService.bind(1L, bindCmd(null)))
			.isInstanceOf(ServiceException.class);
		assertThat(this.tenantPackageService.config(9401L).getPackageId()).isEqualTo(packageId);
	}

	@Test
	@DisplayName("绑定套餐：写入 PACKAGE 池、保留 MANUAL、清理超权角色授权并递增会话版本；重复绑定幂等")
	void bindShouldSyncPackagePoolKeepManualCleanRolesAndBumpVersion() {
		long packageId = createPackage("user_plan", "用户版", List.copyOf(USER_CLOSURE));
		int manualCount = this.tenantResourceService.grant(9401L, List.of(1500L));
		assertThat(manualCount).isEqualTo(DICT_CLOSURE.size());
		assertThat(tenantVersion(9401L)).isEqualTo(1L);

		insertRole(9701L, 9401L);
		insertRoleResources(9701L, union(USER_CLOSURE, ROLE_CLOSURE));

		TenantPackagePreviewVO preview = this.tenantPackageService.preview(9401L, bindCmd(packageId));
		assertThat(preview.getAddedCount()).isEqualTo(USER_CLOSURE.size());
		assertThat(preview.getRemovedCount()).isZero();
		assertThat(preview.getEffectivePoolCount()).isEqualTo(USER_CLOSURE.size() + DICT_CLOSURE.size());
		assertThat(preview.getRoleGrantsToRevoke()).isEqualTo(ROLE_CLOSURE.size());
		assertThat(preview.getRolesAffected()).isEqualTo(1L);
		assertThat(preview.isSessionInvalidated()).isTrue();
		assertThat(tenantVersion(9401L)).as("预览不修改会话版本").isEqualTo(1L);

		TenantPackagePreviewVO result = this.tenantPackageService.bind(9401L, bindCmd(packageId));
		assertThat(result.getAddedCount()).isEqualTo(USER_CLOSURE.size());
		assertThat(result.getRoleGrantsToRevoke()).isEqualTo(ROLE_CLOSURE.size());
		assertThat(result.isSessionInvalidated()).isTrue();
		assertThat(tenantVersion(9401L)).isEqualTo(2L);

		TenantPackageConfigVO config = this.tenantPackageService.config(9401L);
		assertThat(config.getPackageId()).isEqualTo(packageId);
		assertThat(config.getPackageName()).isEqualTo("用户版");
		assertThat(config.getPackageResourceIds()).containsExactlyInAnyOrderElementsOf(USER_CLOSURE);
		assertThat(config.getManualResourceIds()).containsExactlyInAnyOrderElementsOf(DICT_CLOSURE);
		assertThat(config.getEffectiveResourceIds())
			.containsExactlyInAnyOrderElementsOf(union(USER_CLOSURE, DICT_CLOSURE));
		assertThat(sourceCount(9401L, "PACKAGE")).isEqualTo(USER_CLOSURE.size());
		assertThat(sourceCount(9401L, "MANUAL")).isEqualTo(DICT_CLOSURE.size());
		assertThat(roleResourceIds(9701L)).containsExactlyInAnyOrderElementsOf(USER_CLOSURE);

		// 幂等重复绑定：不递增会话版本
		TenantPackagePreviewVO repeat = this.tenantPackageService.bind(9401L, bindCmd(packageId));
		assertThat(repeat.getAddedCount()).isZero();
		assertThat(repeat.getRemovedCount()).isZero();
		assertThat(repeat.getRoleGrantsToRevoke()).isZero();
		assertThat(repeat.isSessionInvalidated()).isFalse();
		assertThat(tenantVersion(9401L)).isEqualTo(2L);

		TenantVO tenant = this.tenantQueryService.detail(9401L);
		assertThat(tenant.getPackageId()).isEqualTo(packageId);
		assertThat(tenant.getPackageName()).isEqualTo("用户版");
	}

	@Test
	@DisplayName("产品包修改：预览与落库一致，自动同步已绑定租户并只清理该租户超权角色授权")
	void updatePackageShouldSyncBoundTenantsAndPreviewMatches() {
		long packageId = createPackage("user_plan", "用户版", List.copyOf(USER_CLOSURE));
		this.tenantPackageService.bind(9401L, bindCmd(packageId));
		long versionBefore = tenantVersion(9401L);

		insertRole(9702L, 9401L);
		insertRoleResources(9702L, union(USER_CLOSURE, ROLE_CLOSURE));
		insertRole(9703L, 9402L);
		this.jdbcTemplate.update("insert into lx_sys_role_resource (role_id, resource_id) values (9703, 1200)");

		ProductPackageImpactCmd previewCmd = new ProductPackageImpactCmd();
		previewCmd.setPackageId(packageId);
		previewCmd.setResourceIds(List.copyOf(ROLE_CLOSURE));
		ProductPackageImpactVO preview = this.productPackageQueryService.previewImpact(previewCmd);
		assertThat(preview.getAddedResources()).hasSize(ROLE_CLOSURE.size());
		assertThat(preview.getRemovedResources()).hasSize(USER_CLOSURE.size());
		assertThat(preview.getAffectedTenants()).isEqualTo(1L);
		assertThat(preview.getRoleGrantsToRevoke()).isEqualTo(USER_CLOSURE.size());
		assertThat(preview.getRolesAffected()).isEqualTo(1L);
		assertThat(preview.getSessionInvalidatedTenants()).isEqualTo(1L);
		assertThat(preview.isChanged()).isTrue();
		assertThat(this.productPackageQueryService.detail(packageId).getResourceIds())
			.containsExactlyInAnyOrderElementsOf(USER_CLOSURE);
		assertThat(tenantVersion(9401L)).isEqualTo(versionBefore);

		ProductPackageUpdateCmd update = new ProductPackageUpdateCmd();
		update.setId(packageId);
		update.setPackageName("角色版");
		update.setRemark("切换菜单");
		update.setResourceIds(List.copyOf(ROLE_CLOSURE));
		ProductPackageImpactVO applied = this.productPackageCommandService.update(update);
		assertThat(applied.getAddedCount()).isEqualTo(preview.getAddedCount());
		assertThat(applied.getRemovedCount()).isEqualTo(preview.getRemovedCount());
		assertThat(applied.getRoleGrantsToRevoke()).isEqualTo(preview.getRoleGrantsToRevoke());
		assertThat(applied.getAffectedTenants()).isEqualTo(1L);
		assertThat(applied.isChanged()).isTrue();

		assertThat(this.productPackageQueryService.detail(packageId).getPackageName()).isEqualTo("角色版");
		assertThat(this.tenantPackageService.config(9401L).getPackageResourceIds())
			.containsExactlyInAnyOrderElementsOf(ROLE_CLOSURE);
		assertThat(roleResourceIds(9702L)).containsExactlyInAnyOrderElementsOf(ROLE_CLOSURE);
		assertThat(roleResourceIds(9703L)).as("未绑定租户不受影响").containsExactly(1200L);
		assertThat(tenantVersion(9401L)).isEqualTo(versionBefore + 1);

		// 未绑定租户 B 的权限池不受影响
		assertThat(this.tenantResourceService.poolResourceIds(9402L)).isEmpty();
	}

	@Test
	@DisplayName("清空套餐：仅回收 PACKAGE、保留 MANUAL、清理超权角色授权；绑定期间禁止删除套餐")
	void clearPackageShouldKeepManualAndDeletingBoundPackageShouldReject() {
		long packageId = createPackage("user_plan", "用户版", List.copyOf(USER_CLOSURE));
		this.tenantResourceService.grant(9401L, List.of(1500L));
		this.tenantPackageService.bind(9401L, bindCmd(packageId));
		insertRole(9704L, 9401L);
		insertRoleResources(9704L, union(USER_CLOSURE, ROLE_CLOSURE));
		long versionBefore = tenantVersion(9401L);

		assertThatThrownBy(() -> this.productPackageCommandService.delete(packageId))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("绑定");

		TenantPackageBindCmd clear = new TenantPackageBindCmd();
		clear.setPackageId(null);
		TenantPackagePreviewVO cleared = this.tenantPackageService.bind(9401L, clear);
		assertThat(cleared.getAddedCount()).isZero();
		assertThat(cleared.getRemovedCount()).isEqualTo(USER_CLOSURE.size());
		assertThat(cleared.getEffectivePoolCount()).isEqualTo(DICT_CLOSURE.size());
		assertThat(cleared.getRoleGrantsToRevoke())
			.isEqualTo(USER_CLOSURE.size() + ROLE_CLOSURE.size());
		assertThat(cleared.isSessionInvalidated()).isTrue();
		assertThat(tenantVersion(9401L)).isEqualTo(versionBefore + 1);

		TenantPackageConfigVO config = this.tenantPackageService.config(9401L);
		assertThat(config.getPackageId()).isNull();
		assertThat(config.getPackageName()).isNull();
		assertThat(config.getPackageResourceIds()).isEmpty();
		assertThat(config.getManualResourceIds()).containsExactlyInAnyOrderElementsOf(DICT_CLOSURE);
		assertThat(config.getEffectiveResourceIds()).containsExactlyInAnyOrderElementsOf(DICT_CLOSURE);
		assertThat(sourceCount(9401L, "PACKAGE")).isZero();
		assertThat(sourceCount(9401L, "MANUAL")).isEqualTo(DICT_CLOSURE.size());
		assertThat(roleResourceIds(9704L)).isEmpty();

		this.productPackageCommandService.delete(packageId);
		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_product_package where id = ?", Long.class, packageId)).isZero();
		assertThat(this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_product_package_resource where package_id = ?",
			Long.class, packageId)).isZero();
	}

	@Test
	@DisplayName("手工权限池：只替换 MANUAL 行并保留 PACKAGE 行，回收时按有效池清理角色授权")
	void manualGrantShouldPreservePackageRows() {
		long packageId = createPackage("role_plan", "角色版", List.copyOf(ROLE_CLOSURE));
		this.tenantPackageService.bind(9401L, bindCmd(packageId));
		long versionAfterBind = tenantVersion(9401L);

		int count = this.tenantResourceService.grant(9401L, List.of(1200L));
		assertThat(count).isEqualTo(ROLE_CLOSURE.size() + USER_CLOSURE.size());
		assertThat(sourceCount(9401L, "PACKAGE")).isEqualTo(ROLE_CLOSURE.size());
		assertThat(sourceCount(9401L, "MANUAL")).isEqualTo(USER_CLOSURE.size());
		assertThat(tenantVersion(9401L)).isEqualTo(versionAfterBind + 1);

		// 手工清空：PACKAGE 仍保留
		int afterClear = this.tenantResourceService.grant(9401L, List.of());
		assertThat(afterClear).isEqualTo(ROLE_CLOSURE.size());
		assertThat(this.tenantResourceService.poolResourceIds(9401L))
			.containsExactlyInAnyOrderElementsOf(ROLE_CLOSURE);
		assertThat(sourceCount(9401L, "MANUAL")).isZero();
		assertThat(sourceCount(9401L, "PACKAGE")).isEqualTo(ROLE_CLOSURE.size());

		// 平台租户不可配置产品包
		assertThatThrownBy(() -> this.tenantPackageService.bind(1L, bindCmd(packageId)))
			.isInstanceOf(ServiceException.class)
			.hasMessageContaining("平台租户");
	}

	@Test
	@DisplayName("资源删除保护：被产品包引用时拒绝删除，从产品包移除后可删")
	void resourceReferencedByPackageShouldNotBeDeleted() {
		ResourceCreateCmd createMenu = new ResourceCreateCmd();
		createMenu.setParentId(1000L);
		createMenu.setResourceType("MENU");
		createMenu.setScope("T");
		createMenu.setResourceCode("it:pkg:menu");
		createMenu.setResourceName("产品包引用测试菜单");
		createMenu.setRoutePath("/it/pkg/menu");
		createMenu.setComponent("system/menu/index");
		long menuId = this.resourceCommandService.create(createMenu);
		long packageId = createPackage("it_pkg_ref", "引用保护测试", List.of(menuId));
		try {
			assertThatThrownBy(() -> this.resourceCommandService.delete(menuId, revisionOf(menuId)))
				.isInstanceOf(ServiceException.class)
				.hasMessageContaining("产品包引用");

			this.productPackageCommandService.delete(packageId);
			this.resourceCommandService.delete(menuId, revisionOf(menuId));
			assertThat(this.jdbcTemplate.queryForObject(
				"select count(*) from lx_sys_resource where id = ?", Long.class, menuId)).isZero();
		}
		finally {
			this.jdbcTemplate.update("delete from lx_sys_product_package_resource where resource_id = ?", menuId);
			this.jdbcTemplate.update("delete from lx_sys_product_package_resource where package_id = ?", packageId);
			this.jdbcTemplate.update("delete from lx_sys_product_package where id = ?", packageId);
			this.jdbcTemplate.update("delete from lx_sys_resource where id = ?", menuId);
		}
	}

	private long createPackage(String code, String name, List<Long> resourceIds) {
		ProductPackageCreateCmd cmd = new ProductPackageCreateCmd();
		cmd.setPackageCode(code);
		cmd.setPackageName(name);
		cmd.setRemark("集成测试");
		cmd.setResourceIds(resourceIds);
		return this.productPackageCommandService.create(cmd);
	}

	private String revisionOf(long resourceId) {
		return this.jdbcTemplate.queryForObject("select revision from lx_sys_resource where id = ?",
			String.class, resourceId).toString();
	}

	private void ensureTenant(long id, String code, String name, String type) {
		this.jdbcTemplate.update("delete from lx_sys_tenant where id = ? or tenant_code = ?", id, code);
		this.jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name, tenant_type, "
				+ "isolation_mode, status, session_version) values (?, ?, ?, ?, 'ROW', 'ACTIVE', 0)",
			id, code, name, type);
	}

	private void insertRole(long roleId, long tenantId) {
		this.jdbcTemplate.update("insert into lx_sys_role (id, tenant_id, role_code, role_name, data_scope, "
				+ "protected, status) values (?, ?, ?, ?, 'SELF', false, 'ACTIVE')",
			roleId, tenantId, "ROLE_" + roleId, "测试角色" + roleId);
	}

	private void insertRoleResources(long roleId, Set<Long> resourceIds) {
		for (Long resourceId : resourceIds) {
			this.jdbcTemplate.update("insert into lx_sys_role_resource (role_id, resource_id) values (?, ?)",
				roleId, resourceId);
		}
	}

	private Set<Long> roleResourceIds(long roleId) {
		return new HashSet<>(this.jdbcTemplate.queryForList(
			"select resource_id from lx_sys_role_resource where role_id = ?", Long.class, roleId));
	}

	private long sourceCount(long tenantId, String source) {
		return this.jdbcTemplate.queryForObject(
			"select count(*) from lx_sys_tenant_resource where tenant_id = ? and grant_source = ?",
			Long.class, tenantId, source);
	}

	private long tenantVersion(long tenantId) {
		return this.jdbcTemplate.queryForObject(
			"select session_version from lx_sys_tenant where id = ?", Long.class, tenantId);
	}
}
