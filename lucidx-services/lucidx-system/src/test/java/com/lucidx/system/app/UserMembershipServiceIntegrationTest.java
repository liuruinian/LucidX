package com.lucidx.system.app;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.DepartmentCreateCmd;
import com.lucidx.system.app.dto.DepartmentUpdateCmd;
import com.lucidx.system.app.dto.OrganizationCreateCmd;
import com.lucidx.system.app.dto.PostCreateCmd;
import com.lucidx.system.app.dto.PostUpdateCmd;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserMembershipCmd;
import com.lucidx.system.app.dto.UserPageQuery;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.service.UserMembershipService;
import com.lucidx.system.app.service.UserQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserMembershipServiceIntegrationTest extends AbstractPersistenceIntegrationTest {
	private static final LxTenant CONTEXT_A = LxTenant.of(9701L, "member-a", IsolationMode.ROW, 0L);
	private static final LxTenant CONTEXT_B = LxTenant.of(9702L, "member-b", IsolationMode.ROW, 0L);
	private final OrganizationCommandService directory;
	private final UserCommandService users;
	private final UserQueryService userQueries;
	private final UserMembershipService memberships;

	@Autowired
	UserMembershipServiceIntegrationTest(
		JdbcTemplate jdbcTemplate,
		OrganizationCommandService directory,
		UserCommandService users,
		UserQueryService userQueries,
		UserMembershipService memberships
	) {
		super(jdbcTemplate);
		this.directory = directory;
		this.users = users;
		this.userQueries = userQueries;
		this.memberships = memberships;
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
		ensureTenant(9701L, "member-a");
		ensureTenant(9702L, "member-b");
	}

	@Test
	void legacyUserShouldRemainUnassigned() {
		long user = as(CONTEXT_A, () -> user("alice"));
		assertThat(as(CONTEXT_A, () -> this.memberships.detail(user).departmentIds())).isEmpty();
		assertThat(as(CONTEXT_A, () -> this.memberships.detail(user).primaryDepartmentId())).isNull();
		assertThat(as(CONTEXT_A, () -> this.userQueries.detail(user).getPrimaryDepartmentName())).isNull();
		assertThat(as(CONTEXT_A, () -> this.userQueries.page(new UserPageQuery()).records().getFirst().getPostNames()))
				.isEmpty();
		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_organization", Long.class)).isZero();
	}

	@Test
	void membershipShouldPersistTrustedTenantAndNotGrantRoles() {
		long organization = as(CONTEXT_A, () -> organization("HQ"));
		long primary = as(CONTEXT_A, () -> department(organization, "RD"));
		long secondary = as(CONTEXT_A, () -> department(organization, "QA"));
		long post = as(CONTEXT_A, () -> post(organization, "ENG"));
		long user = as(CONTEXT_A, () -> user("alice"));
		run(CONTEXT_A, () -> this.memberships.replace(user,
				new UserMembershipCmd(primary, List.of(secondary, primary, primary), List.of(post, post))));
		assertThat(as(CONTEXT_A, () -> this.memberships.detail(user).departmentIds()))
				.containsExactlyInAnyOrder(primary,
				secondary);
		assertThat(as(CONTEXT_A, () -> this.memberships.detail(user).postIds())).containsExactly(post);
		assertThat(this.jdbcTemplate.queryForList("select tenant_id from lx_sys_user_department where user_id=?",
				Long.class, user))
			.containsOnly(9701L);
		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_user_role where user_id=?",
				Long.class, user)).isZero();
		assertThat(as(CONTEXT_A, () -> this.userQueries.detail(user).getPrimaryDepartmentName())).isEqualTo("RD");
		assertThat(as(CONTEXT_A, () -> this.userQueries.page(new UserPageQuery()).records().getFirst().getPostNames()))
				.containsExactly("ENG");
		assertThat(userVersion(user)).isOne();
		assertThat(version()).isZero();
	}

	@Test
	void noopOrderChangesShouldNotBumpAndPrimaryChangesShouldBumpOnce() {
		long organization = as(CONTEXT_A, () -> organization("HQ"));
		long first = as(CONTEXT_A, () -> department(organization, "RD"));
		long second = as(CONTEXT_A, () -> department(organization, "QA"));
		long user = as(CONTEXT_A, () -> user("alice"));
		run(CONTEXT_A, () -> this.memberships.replace(user,
				new UserMembershipCmd(first, List.of(first, second), List.of())));
		run(CONTEXT_A, () -> this.memberships.replace(user,
				new UserMembershipCmd(first, List.of(second, first, first), List.of())));
		assertThat(userVersion(user)).isOne();
		run(CONTEXT_A, () -> this.memberships.replace(user,
				new UserMembershipCmd(second, List.of(first, second), List.of())));
		assertThat(userVersion(user)).isEqualTo(2L);
		run(CONTEXT_A, () -> this.memberships.replace(user, new UserMembershipCmd(null, List.of(), List.of())));
		run(CONTEXT_A, () -> this.memberships.replace(user, new UserMembershipCmd(null, List.of(), List.of())));
		assertThat(userVersion(user)).isEqualTo(3L);
	}

	@Test
	void foreignUserAndForeignDirectoryIdsShouldNotBeAccepted() {
		long user = as(CONTEXT_A, () -> user("alice"));
		long organization = as(CONTEXT_B, () -> organization("HQ"));
		long department = as(CONTEXT_B, () -> department(organization, "RD"));
		assertThatThrownBy(() -> as(CONTEXT_B, () -> this.memberships.detail(user)))
				.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> run(CONTEXT_B, () -> this.memberships.replace(user,
				new UserMembershipCmd(null, List.of(), List.of()))))
			.isInstanceOf(ServiceException.class);
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.memberships.replace(user,
				new UserMembershipCmd(department, List.of(department), List.of()))))
			.isInstanceOf(ServiceException.class);
		assertThat(version()).isZero();
		assertThat(as(CONTEXT_A, () -> this.memberships.detail(user).departmentIds())).isEmpty();
	}

	@Test
	void postMustBelongToSelectedDepartmentOrganization() {
		long firstOrganization = as(CONTEXT_A, () -> organization("ONE"));
		long secondOrganization = as(CONTEXT_A, () -> organization("TWO"));
		long department = as(CONTEXT_A, () -> department(firstOrganization, "RD"));
		long post = as(CONTEXT_A, () -> post(secondOrganization, "ENG"));
		long user = as(CONTEXT_A, () -> user("alice"));
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.memberships.replace(user,
				new UserMembershipCmd(department, List.of(department), List.of(post)))))
			.hasMessageContaining("岗位须属于");
		assertThat(version()).isZero();
		assertThat(as(CONTEXT_A, () -> this.memberships.detail(user).departmentIds())).isEmpty();
	}

	@Test
	void disabledAncestorAndPostMustRejectNewBindings() {
		long organization = as(CONTEXT_A, () -> organization("HQ"));
		long parent = as(CONTEXT_A, () -> department(organization, "RD"));
		long child = as(CONTEXT_A, () -> this.directory.createDepartment(new DepartmentCreateCmd(organization,
				parent, "QA", "QA", 0)));
		long post = as(CONTEXT_A, () -> post(organization, "ENG"));
		long user = as(CONTEXT_A, () -> user("alice"));
		run(CONTEXT_A, () -> this.directory.updatePost(new PostUpdateCmd(post, "ENG", 0, "DISABLED")));
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.memberships.replace(user,
				new UserMembershipCmd(child, List.of(child), List.of(post)))))
			.hasMessageContaining("岗位已停用");
		run(CONTEXT_A, () -> this.directory.updateDepartment(new DepartmentUpdateCmd(parent, 0L, "RD", 0, "DISABLED")));
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.memberships.replace(user,
				new UserMembershipCmd(child, List.of(child), List.of()))))
			.hasMessageContaining("上级部门");
		assertThat(as(CONTEXT_A, () -> this.memberships.detail(user).departmentIds())).isEmpty();
	}

	@Test
	void deletionShouldProtectReferencesAndUserDeletionShouldCascadeBindings() {
		long organization = as(CONTEXT_A, () -> organization("HQ"));
		long department = as(CONTEXT_A, () -> department(organization, "RD"));
		long post = as(CONTEXT_A, () -> post(organization, "ENG"));
		long user = as(CONTEXT_A, () -> user("alice"));
		run(CONTEXT_A, () -> this.memberships.replace(user, new UserMembershipCmd(department, List.of(department),
				List.of(post))));
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.directory.deleteDepartment(department)))
				.hasMessageContaining("alice");
		assertThatThrownBy(() -> run(CONTEXT_A, () -> this.directory.deletePost(post))).hasMessageContaining("alice");
		long tenantBeforeDelete = version();
		run(CONTEXT_A, () -> this.users.delete(user));
		assertThat(version()).isEqualTo(tenantBeforeDelete);
		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_user_department where user_id=?",
				Long.class, user)).isZero();
		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_user_post where user_id=?",
				Long.class, user)).isZero();
		run(CONTEXT_A, () -> this.directory.deleteDepartment(department));
		run(CONTEXT_A, () -> this.directory.deletePost(post));
		run(CONTEXT_A, () -> this.directory.deleteOrganization(organization));
	}

	@Test
	void existingRolesAndInvalidPrimaryShouldRemainUntouched() {
		this.jdbcTemplate.update("""
			insert into lx_sys_role(id, tenant_id, role_code, role_name)
			values (10, 9701, 'TEST_ONE', '成员角色')
			""");
		try {
			long organization = as(CONTEXT_A, () -> organization("HQ"));
			long department = as(CONTEXT_A, () -> department(organization, "RD"));
			long user = as(CONTEXT_A, () -> user("alice"));
			UserRoleCmd roles = new UserRoleCmd();
			roles.setRoleIds(List.of(10L));
			run(CONTEXT_A, () -> this.users.bindRoles(user, roles));
			long before = version();
			assertThatThrownBy(() -> run(CONTEXT_A, () -> this.memberships.replace(user,
					new UserMembershipCmd(999L, List.of(department), List.of()))))
				.isInstanceOf(ServiceException.class);
			assertThat(version()).isEqualTo(before);
			run(CONTEXT_A, () -> this.memberships.replace(user, new UserMembershipCmd(department, List.of(department),
					List.of())));
			assertThat(as(CONTEXT_A, () -> this.userQueries.detail(user).getRoleIds())).containsExactly(10L);
		}
		finally {
			this.jdbcTemplate
					.update("delete from lx_sys_role where tenant_id = ? and role_code in ('TEST_ONE', 'TEST_TWO')",
					9701L);
		}
	}

	@Test
	void concurrentIdenticalBindingsShouldBumpOnlyOnce() throws Exception {
		long organization = as(CONTEXT_A, () -> organization("HQ"));
		long department = as(CONTEXT_A, () -> department(organization, "RD"));
		long user = as(CONTEXT_A, () -> user("alice"));
		UserMembershipCmd cmd = new UserMembershipCmd(department, List.of(department), List.of());
		CountDownLatch start = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<Boolean> first = executor.submit(() -> {
				start.await();
				run(CONTEXT_A, () -> this.memberships.replace(user, cmd));
				return true;
			});
			Future<Boolean> second = executor.submit(() -> {
				start.await();
				run(CONTEXT_A, () -> this.memberships.replace(user, cmd));
				return true;
			});
			start.countDown();
			assertThat(first.get(20, TimeUnit.SECONDS)).isTrue();
			assertThat(second.get(20, TimeUnit.SECONDS)).isTrue();
		}
		assertThat(userVersion(user)).isOne();
		assertThat(as(CONTEXT_A, () -> this.memberships.detail(user).departmentIds())).containsExactly(department);
	}

	@Test
	void identicalDisabledBindingsCanBeReadOrClearedWithoutAccidentalNoopInvalidation() {
		long organization = as(CONTEXT_A, () -> organization("HQ"));
		long department = as(CONTEXT_A, () -> department(organization, "RD"));
		long user = as(CONTEXT_A, () -> user("alice"));
		UserMembershipCmd cmd = new UserMembershipCmd(department, List.of(department), List.of());
		run(CONTEXT_A, () -> this.memberships.replace(user, cmd));
		run(CONTEXT_A, () -> this.directory.updateDepartment(new DepartmentUpdateCmd(department,
				0L, "RD", 0, "DISABLED")));
		long userBefore = userVersion(user);
		long tenantBefore = version();
		run(CONTEXT_A, () -> this.memberships.replace(user, cmd));
		assertThat(userVersion(user)).isEqualTo(userBefore);
		assertThat(version()).isEqualTo(tenantBefore);
		assertThat(as(CONTEXT_A, () -> this.memberships.detail(user).departmentIds())).containsExactly(department);
		run(CONTEXT_A, () -> this.memberships.replace(user, new UserMembershipCmd(null, List.of(), List.of())));
		assertThat(userVersion(user)).isEqualTo(userBefore + 1);
		assertThat(version()).isEqualTo(tenantBefore);
	}

	private long user(String name) {
		UserCreateCmd cmd = new UserCreateCmd();
		cmd.setUsername(name);
		cmd.setPassword("TestPassword-123!");
		return this.users.create(cmd);
	}

	private long organization(String code) {
		return this.directory.createOrganization(new OrganizationCreateCmd(code, code, 0));
	}

	private long department(long organization, String code) {
		return this.directory.createDepartment(new DepartmentCreateCmd(organization, 0L, code, code, 0));
	}

	private long post(long organization, String code) {
		return this.directory.createPost(new PostCreateCmd(organization, code, code, 0));
	}

	private long version() {
		return this.jdbcTemplate.queryForObject("select session_version from lx_sys_tenant where id=9701", Long.class);
	}

	private long userVersion(long userId) {
		return this.jdbcTemplate.queryForObject(
				"select user_session_version from lx_sys_user where id=?", Long.class, userId);
	}

	private void ensureTenant(long id, String code) {
		this.jdbcTemplate.update("""
			insert into lx_sys_tenant(id,tenant_code,tenant_name) values(?,?,?) on conflict(id) do update\
			\sset status='ACTIVE',session_version=0\
			""", id, code, code);
	}
}
