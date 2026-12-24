package com.lucidx.system.app;

import java.util.concurrent.CountDownLatch;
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
import com.lucidx.system.app.dto.DepartmentCreateCmd;
import com.lucidx.system.app.dto.DepartmentUpdateCmd;
import com.lucidx.system.app.dto.OrganizationCreateCmd;
import com.lucidx.system.app.dto.OrganizationPageQuery;
import com.lucidx.system.app.dto.OrganizationUpdateCmd;
import com.lucidx.system.app.dto.PostCreateCmd;
import com.lucidx.system.app.dto.PostPageQuery;
import com.lucidx.system.app.dto.PostUpdateCmd;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.service.TenantCommandService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrganizationServiceIntegrationTest extends AbstractPersistenceIntegrationTest {
	private static final LxTenant CONTEXT_A = LxTenant.of(9601L, "org-a", IsolationMode.ROW, 0L);
	private static final LxTenant CONTEXT_B = LxTenant.of(9602L, "org-b", IsolationMode.ROW, 0L);
	private final OrganizationCommandService commands;
	private final OrganizationQueryService queries;
	private final TenantCommandService tenants;

	@Autowired
	OrganizationServiceIntegrationTest(
		JdbcTemplate jdbcTemplate,
		OrganizationCommandService commands,
		OrganizationQueryService queries,
		TenantCommandService tenants
	) {
		super(jdbcTemplate);
		this.commands = commands;
		this.queries = queries;
		this.tenants = tenants;
	}

	private static <T> T as(LxTenant tenant, Supplier<T> operation) {
		return TenantContextHolder.callWith(tenant, operation);
	}

	private static void run(LxTenant tenant, Runnable operation) {
		TenantContextHolder.runWith(tenant, operation);
	}

	@BeforeEach
	void prepare() {
		this.jdbcTemplate.execute("truncate table lx_sys_user_role");
		this.jdbcTemplate.execute("""
			truncate table lx_sys_role_scope_organization,lx_sys_role_scope_department,lx_sys_user_post,\
			lx_sys_user_department,lx_sys_post,lx_sys_department,lx_sys_organization,lx_sys_user\
			""");
		ensureTenant(9601L, "org-a");
		ensureTenant(9602L, "org-b");
	}

	@Test
	void organizationCrudShouldBeTenantScopedAndCaseInsensitive() {
		long id = as(CONTEXT_A, () -> organization("HQ", "研发总部"));
		as(CONTEXT_B, () -> organization("hq", "另一企业总部"));
		assertThatThrownBy(() -> as(CONTEXT_A, () -> organization("hq", "重复"))).isInstanceOf(ServiceException.class);
		OrganizationPageQuery query = new OrganizationPageQuery();
		query.setKeyword("hQ");
		assertThat(as(CONTEXT_A, () -> this.queries.organizations(query).total())).isEqualTo(1L);
		assertThat(as(CONTEXT_B, () -> this.queries.organizations(query).records().getFirst().organizationName()))
				.isEqualTo("另一企业总部");
		run(CONTEXT_A, () -> this.commands.updateOrganization(new OrganizationUpdateCmd(id, "新总部", 1, null)));
		assertThat(as(CONTEXT_A, () -> this.queries.organization(id).organizationName())).isEqualTo("新总部");
		assertThat(version()).isZero();
		run(CONTEXT_A, () -> this.commands.deleteOrganization(id));
		assertThatThrownBy(() -> as(CONTEXT_A, () -> this.queries.organization(id)))
				.isInstanceOf(ServiceException.class);
		as(CONTEXT_A, () -> organization("HQ", "编码可复用"));
	}

	@Test
	void staleDirectoryVersionsCannotOverwriteNewerOrganizationDepartmentOrPost() {
		long organization = as(CONTEXT_A, () -> organization("VERSION", "版本组织"));
		String organizationRevision = as(CONTEXT_A, () -> this.queries.organization(organization).revision());
		run(CONTEXT_A, () -> this.commands.updateOrganization(
			new OrganizationUpdateCmd(organization, "新组织", 0, "ACTIVE", organizationRevision)));
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.commands.updateOrganization(
			new OrganizationUpdateCmd(organization, "旧组织", 0, "ACTIVE", organizationRevision))))
			.isInstanceOf(ServiceException.class).hasMessageContaining("其他操作修改");

		long department = as(CONTEXT_A, () -> department(organization, 0L, "VERSION", "版本部门"));
		String departmentRevision = as(CONTEXT_A, () -> this.queries.department(department).revision());
		run(CONTEXT_A, () -> this.commands.updateDepartment(
			new DepartmentUpdateCmd(department, 0L, "新部门", 0, "ACTIVE", departmentRevision)));
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.commands.updateDepartment(
			new DepartmentUpdateCmd(department, 0L, "旧部门", 0, "ACTIVE", departmentRevision))))
			.isInstanceOf(ServiceException.class).hasMessageContaining("其他操作修改");

		long post = as(CONTEXT_A,
			() -> this.commands.createPost(new PostCreateCmd(organization, "VERSION", "版本岗位", 0)));
		String postRevision = as(CONTEXT_A, () -> this.queries.post(post).revision());
		run(CONTEXT_A, () -> this.commands.updatePost(
			new PostUpdateCmd(post, "新岗位", 0, "ACTIVE", postRevision)));
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.commands.updatePost(
			new PostUpdateCmd(post, "旧岗位", 0, "ACTIVE", postRevision))))
			.isInstanceOf(ServiceException.class).hasMessageContaining("其他操作修改");
	}

	@Test
	void departmentTreeShouldReadOneThousandFlatNodesWithoutTruncation() {
		long organization = as(CONTEXT_A, () -> organization("LARGE", "大规模组织"));
		this.jdbcTemplate.update("""
			insert into lx_sys_department(tenant_id, id, organization_id, parent_id, department_code,
				department_name, sort_no, status)
			select 9601, 700000 + n, ?, 0, 'D' || n, '部门' || n, n, 'ACTIVE'
			from generate_series(1, 1000) n
			""", organization);

		assertThat(as(CONTEXT_A, () -> this.queries.departmentTree(organization))).hasSize(1000);
	}

	@Test
	void departmentTreeShouldRejectCyclesAndReferencesAndKeepNoopIdempotent() {
		long organization = as(CONTEXT_A, () -> organization("HQ", "总部"));
		long root = as(CONTEXT_A, () -> department(organization, 0L, "RD", "研发"));
		long child = as(CONTEXT_A, () -> department(organization, root, "QA", "测试"));
		assertThat(as(CONTEXT_A, () -> this.queries.departmentTree(organization).getFirst().children().getFirst().id()))
				.isEqualTo(child);
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.commands.deleteDepartment(root))).hasMessageContaining("测试");
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.commands
				.updateDepartment(new DepartmentUpdateCmd(root, child, "研发", 0, null))))
			.isInstanceOf(ServiceException.class).hasMessageContaining("循环");
		assertThat(version()).isZero();
		run(CONTEXT_A, () -> this.commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "测试", 0, "ACTIVE")));
		assertThat(version()).isEqualTo(1L);
		run(CONTEXT_A, () -> this.commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "测试", 0, "ACTIVE")));
		run(CONTEXT_A, () -> this.commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "质量测试", 5, null)));
		assertThat(version()).isEqualTo(1L);
		run(CONTEXT_A, () -> this.commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "质量测试", 5, "DISABLED")));
		run(CONTEXT_A, () -> this.commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "质量测试", 5, "DISABLED")));
		assertThat(version()).isEqualTo(2L);
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.commands.deleteOrganization(organization)))
				.hasMessageContaining("研发");
	}

	@Test
	void departmentCannotUseParentFromAnotherOrganization() {
		long first = as(CONTEXT_A, () -> organization("ONE", "组织一"));
		long second = as(CONTEXT_A, () -> organization("TWO", "组织二"));
		long parent = as(CONTEXT_A, () -> department(first, 0L, "RD", "研发"));
		assertThatThrownBy(() -> as(CONTEXT_A, () -> department(second, parent, "QA", "跨组织部门")))
			.isInstanceOf(ServiceException.class).hasMessageContaining("同一组织");
	}

	@Test
	void postCrudAndStatusShouldKeepOrganizationAndVersion() {
		long organization = as(CONTEXT_A, () -> organization("HQ", "总部"));
		long post = as(CONTEXT_A, () -> this.commands.createPost(new PostCreateCmd(organization, "ENG", "工程师", 0)));
		assertThatThrownBy(() -> as(CONTEXT_A, () -> this.commands
				.createPost(new PostCreateCmd(organization, "eng", "重复岗位", 0))))
			.isInstanceOf(ServiceException.class);
		run(CONTEXT_A, () -> this.commands.updatePost(new PostUpdateCmd(post, "高级工程师", 2, "DISABLED")));
		run(CONTEXT_A, () -> this.commands.updatePost(new PostUpdateCmd(post, "高级工程师", 2, "DISABLED")));
		assertThat(version()).isEqualTo(1L);
		assertThat(as(CONTEXT_A, () -> this.queries.posts(new PostPageQuery()).records().getFirst().postName()))
				.isEqualTo("高级工程师");
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.commands.deleteOrganization(organization)))
				.hasMessageContaining("高级工程师");
		run(CONTEXT_A, () -> this.commands.deletePost(post));
		run(CONTEXT_A, () -> this.commands.deleteOrganization(organization));
	}

	@Test
	void foreignTenantAndPlatformWideWritesShouldBeRejected() {
		long organization = as(CONTEXT_A, () -> organization("HQ", "总部"));
		long department = as(CONTEXT_A, () -> department(organization, 0L, "RD", "研发"));
		long post = as(CONTEXT_A, () -> this.commands.createPost(new PostCreateCmd(organization, "ENG", "工程师", 0)));
		assertThatThrownBy(() -> as(CONTEXT_B, () -> this.queries.organization(organization)))
				.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> as(CONTEXT_B, () -> department(organization, 0L, "QA", "测试")))
				.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> run(CONTEXT_B, () -> this.commands.deleteDepartment(department)))
				.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> run(CONTEXT_B, () -> this.commands.deletePost(post)))
				.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> as(LxTenant.platformWide(1L, "platform", 0L), () -> organization("BAD", "错误")))
			.isInstanceOf(ServiceException.class);
	}

	@Test
	void disabledOrganizationsAndAncestorsShouldRejectNewAssignments() {
		long organization = as(CONTEXT_A, () -> organization("HQ", "总部"));
		run(CONTEXT_A, () -> this.commands.updateOrganization(new OrganizationUpdateCmd(organization,
				"总部", 0, "DISABLED")));
		assertThatThrownBy(() -> as(CONTEXT_A, () -> department(organization, 0L, "RD", "研发")))
				.hasMessageContaining("停用");
		assertThatThrownBy(() -> as(CONTEXT_A, () -> this.commands
				.createPost(new PostCreateCmd(organization, "ENG", "工程师", 0))))
			.hasMessageContaining("停用");
		run(CONTEXT_A, () -> this.commands.updateOrganization(new OrganizationUpdateCmd(organization,
				"总部", 0, "ACTIVE")));
		long parent = as(CONTEXT_A, () -> department(organization, 0L, "RD", "研发"));
		long child = as(CONTEXT_A, () -> department(organization, parent, "QA", "测试"));
		run(CONTEXT_A, () -> this.commands.updateDepartment(new DepartmentUpdateCmd(parent, 0L, "研发", 0, "DISABLED")));
		assertThatThrownBy(() -> as(CONTEXT_A, () -> department(organization, child, "SUB", "下级")))
				.hasMessageContaining("停用");
	}

	@Test
	void concurrentMovesShouldNotCreateCycle() throws Exception {
		long organization = as(CONTEXT_A, () -> organization("HQ", "总部"));
		long first = as(CONTEXT_A, () -> department(organization, 0L, "ONE", "部门一"));
		long second = as(CONTEXT_A, () -> department(organization, 0L, "TWO", "部门二"));
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<Boolean> firstValue = executor.submit(() -> move(start, first, second, "部门一"));
			Future<Boolean> secondValue = executor.submit(() -> move(start, second, first, "部门二"));
			start.countDown();
			assertThat((firstValue.get(20, TimeUnit.SECONDS) ? 1 : 0) + (secondValue.get(20, TimeUnit.SECONDS) ? 1 : 0))
					.isEqualTo(1);
		}
		assertThat(as(CONTEXT_A, () -> this.queries.departmentTree(organization))).hasSize(1);
	}

	@Test
	void tenantDeletionShouldRejectOrganizationReferences() {
		long organization = as(CONTEXT_A, () -> organization("HQ", "总部"));
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.tenants.delete(9601L))).hasMessageContaining("总部");
		run(CONTEXT_A, () -> this.commands.deleteOrganization(organization));
		run(CONTEXT_A, () -> this.tenants.delete(9601L));
	}

	private boolean move(CountDownLatch start, long id, long parent, String name) throws Exception {
		start.await();
		try {
			run(CONTEXT_A, () -> this.commands.updateDepartment(new DepartmentUpdateCmd(id, parent, name, 0, null)));
			return true;
		}
		catch (ServiceException error) {
			if (error.getCode() != ErrorCode.PARAM_INVALID.getCode()) {
				throw error;
			}
			return false;
		}
	}

	private long organization(String code, String name) {
		return this.commands.createOrganization(new OrganizationCreateCmd(code, name, 0));
	}

	private long department(long organization, Long parent, String code, String name) {
		return this.commands.createDepartment(new DepartmentCreateCmd(organization, parent, code, name, 0));
	}

	private long version() {
		return this.jdbcTemplate.queryForObject("select session_version from lx_sys_tenant where id=9601", Long.class);
	}

	private void ensureTenant(long id, String code) {
		this.jdbcTemplate.update("""
			insert into lx_sys_tenant(id,tenant_code,tenant_name) values(?,?,?) on conflict(id) do update\
			\sset status='ACTIVE',session_version=0\
			""", id, code, code);
	}
}
