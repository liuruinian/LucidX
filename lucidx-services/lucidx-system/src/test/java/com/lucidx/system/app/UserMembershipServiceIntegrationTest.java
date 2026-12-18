package com.lucidx.system.app;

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

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserMembershipServiceIntegrationTest extends AbstractPersistenceIntegrationTest {
    private static final LxTenant A = LxTenant.of(9701L, "member-a", IsolationMode.ROW, 0L);
    private static final LxTenant B = LxTenant.of(9702L, "member-b", IsolationMode.ROW, 0L);
    @Autowired
    private OrganizationCommandService directory;
    @Autowired
    private UserCommandService users;
    @Autowired
    private UserQueryService userQueries;
    @Autowired
    private UserMembershipService memberships;

    private static <T> T as(LxTenant tenant, Supplier<T> operation) {
        return TenantContextHolder.callWith(tenant, operation);
    }

    private static void run(LxTenant tenant, Runnable operation) {
        TenantContextHolder.runWith(tenant, operation);
    }

    @BeforeEach
    void prepare() {
        jdbcTemplate.execute("truncate table lx_sys_user_role");
        jdbcTemplate.execute("truncate table lx_sys_role_scope_organization,lx_sys_role_scope_department,lx_sys_user_post,lx_sys_user_department,lx_sys_post,lx_sys_department,lx_sys_organization,lx_sys_user");
        ensureTenant(9701L, "member-a");
        ensureTenant(9702L, "member-b");
    }

    @Test
    void legacyUserShouldRemainUnassigned() {
        long user = as(A, () -> user("alice"));
        assertThat(as(A, () -> memberships.detail(user).departmentIds())).isEmpty();
        assertThat(as(A, () -> memberships.detail(user).primaryDepartmentId())).isNull();
        assertThat(as(A, () -> userQueries.detail(user).getPrimaryDepartmentName())).isNull();
        assertThat(as(A, () -> userQueries.page(new UserPageQuery()).records().getFirst().getPostNames())).isEmpty();
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_organization", Long.class)).isZero();
    }

    @Test
    void membershipShouldPersistTrustedTenantAndNotGrantRoles() {
        long organization = as(A, () -> organization("HQ"));
        long primary = as(A, () -> department(organization, "RD"));
        long secondary = as(A, () -> department(organization, "QA"));
        long post = as(A, () -> post(organization, "ENG"));
        long user = as(A, () -> user("alice"));
        run(A, () -> memberships.replace(user, new UserMembershipCmd(primary, List.of(secondary, primary, primary), List.of(post, post))));
        assertThat(as(A, () -> memberships.detail(user).departmentIds())).containsExactlyInAnyOrder(primary, secondary);
        assertThat(as(A, () -> memberships.detail(user).postIds())).containsExactly(post);
        assertThat(jdbcTemplate.queryForList("select tenant_id from lx_sys_user_department where user_id=?", Long.class, user))
            .containsOnly(9701L);
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_user_role where user_id=?", Long.class, user)).isZero();
        assertThat(as(A, () -> userQueries.detail(user).getPrimaryDepartmentName())).isEqualTo("RD");
        assertThat(as(A, () -> userQueries.page(new UserPageQuery()).records().getFirst().getPostNames())).containsExactly("ENG");
        assertThat(version()).isEqualTo(1L);
    }

    @Test
    void noopOrderChangesShouldNotBumpAndPrimaryChangesShouldBumpOnce() {
        long organization = as(A, () -> organization("HQ"));
        long first = as(A, () -> department(organization, "RD"));
        long second = as(A, () -> department(organization, "QA"));
        long user = as(A, () -> user("alice"));
        run(A, () -> memberships.replace(user, new UserMembershipCmd(first, List.of(first, second), List.of())));
        run(A, () -> memberships.replace(user, new UserMembershipCmd(first, List.of(second, first, first), List.of())));
        assertThat(version()).isEqualTo(1L);
        run(A, () -> memberships.replace(user, new UserMembershipCmd(second, List.of(first, second), List.of())));
        assertThat(version()).isEqualTo(2L);
        run(A, () -> memberships.replace(user, new UserMembershipCmd(null, List.of(), List.of())));
        run(A, () -> memberships.replace(user, new UserMembershipCmd(null, List.of(), List.of())));
        assertThat(version()).isEqualTo(3L);
    }

    @Test
    void foreignUserAndForeignDirectoryIdsShouldNotBeAccepted() {
        long user = as(A, () -> user("alice"));
        long organization = as(B, () -> organization("HQ"));
        long department = as(B, () -> department(organization, "RD"));
        assertThatThrownBy(() -> as(B, () -> memberships.detail(user))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> run(B, () -> memberships.replace(user, new UserMembershipCmd(null, List.of(), List.of()))))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> run(A, () -> memberships.replace(user, new UserMembershipCmd(department, List.of(department), List.of()))))
            .isInstanceOf(ServiceException.class);
        assertThat(version()).isZero();
        assertThat(as(A, () -> memberships.detail(user).departmentIds())).isEmpty();
    }

    @Test
    void postMustBelongToSelectedDepartmentOrganization() {
        long firstOrganization = as(A, () -> organization("ONE"));
        long secondOrganization = as(A, () -> organization("TWO"));
        long department = as(A, () -> department(firstOrganization, "RD"));
        long post = as(A, () -> post(secondOrganization, "ENG"));
        long user = as(A, () -> user("alice"));
        assertThatThrownBy(() -> run(A, () -> memberships.replace(user, new UserMembershipCmd(department, List.of(department), List.of(post)))))
            .hasMessageContaining("岗位须属于");
        assertThat(version()).isZero();
        assertThat(as(A, () -> memberships.detail(user).departmentIds())).isEmpty();
    }

    @Test
    void disabledAncestorAndPostMustRejectNewBindings() {
        long organization = as(A, () -> organization("HQ"));
        long parent = as(A, () -> department(organization, "RD"));
        long child = as(A, () -> directory.createDepartment(new DepartmentCreateCmd(organization, parent, "QA", "QA", 0)));
        long post = as(A, () -> post(organization, "ENG"));
        long user = as(A, () -> user("alice"));
        run(A, () -> directory.updatePost(new PostUpdateCmd(post, "ENG", 0, "DISABLED")));
        assertThatThrownBy(() -> run(A, () -> memberships.replace(user, new UserMembershipCmd(child, List.of(child), List.of(post)))))
            .hasMessageContaining("岗位已停用");
        run(A, () -> directory.updateDepartment(new DepartmentUpdateCmd(parent, 0L, "RD", 0, "DISABLED")));
        assertThatThrownBy(() -> run(A, () -> memberships.replace(user, new UserMembershipCmd(child, List.of(child), List.of()))))
            .hasMessageContaining("上级部门");
        assertThat(as(A, () -> memberships.detail(user).departmentIds())).isEmpty();
    }

    @Test
    void deletionShouldProtectReferencesAndUserDeletionShouldCascadeBindings() {
        long organization = as(A, () -> organization("HQ"));
        long department = as(A, () -> department(organization, "RD"));
        long post = as(A, () -> post(organization, "ENG"));
        long user = as(A, () -> user("alice"));
        run(A, () -> memberships.replace(user, new UserMembershipCmd(department, List.of(department), List.of(post))));
        assertThatThrownBy(() -> run(A, () -> directory.deleteDepartment(department))).hasMessageContaining("alice");
        assertThatThrownBy(() -> run(A, () -> directory.deletePost(post))).hasMessageContaining("alice");
        long beforeDelete = version();
        run(A, () -> users.delete(user));
        assertThat(version()).isEqualTo(beforeDelete + 1);
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_user_department where user_id=?", Long.class, user)).isZero();
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_user_post where user_id=?", Long.class, user)).isZero();
        run(A, () -> directory.deleteDepartment(department));
        run(A, () -> directory.deletePost(post));
        run(A, () -> directory.deleteOrganization(organization));
    }

    @Test
    void existingRolesAndInvalidPrimaryShouldRemainUntouched() {
        long organization = as(A, () -> organization("HQ"));
        long department = as(A, () -> department(organization, "RD"));
        long user = as(A, () -> user("alice"));
        UserRoleCmd roles = new UserRoleCmd();
        roles.setRoleIds(List.of(10L));
        run(A, () -> users.bindRoles(user, roles));
        long before = version();
        assertThatThrownBy(() -> run(A, () -> memberships.replace(user, new UserMembershipCmd(999L, List.of(department), List.of()))))
            .isInstanceOf(ServiceException.class);
        assertThat(version()).isEqualTo(before);
        run(A, () -> memberships.replace(user, new UserMembershipCmd(department, List.of(department), List.of())));
        assertThat(as(A, () -> userQueries.detail(user).getRoleIds())).containsExactly(10L);
    }

    @Test
    void concurrentIdenticalBindingsShouldBumpOnlyOnce() throws Exception {
        long organization = as(A, () -> organization("HQ"));
        long department = as(A, () -> department(organization, "RD"));
        long user = as(A, () -> user("alice"));
        var cmd = new UserMembershipCmd(department, List.of(department), List.of());
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                run(A, () -> memberships.replace(user, cmd));
                return true;
            });
            var second = executor.submit(() -> {
                start.await();
                run(A, () -> memberships.replace(user, cmd));
                return true;
            });
            start.countDown();
            assertThat(first.get(20, TimeUnit.SECONDS)).isTrue();
            assertThat(second.get(20, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(version()).isEqualTo(1L);
        assertThat(as(A, () -> memberships.detail(user).departmentIds())).containsExactly(department);
    }

    @Test
    void identicalDisabledBindingsCanBeReadOrClearedWithoutAccidentalNoopInvalidation() {
        long organization = as(A, () -> organization("HQ"));
        long department = as(A, () -> department(organization, "RD"));
        long user = as(A, () -> user("alice"));
        var cmd = new UserMembershipCmd(department, List.of(department), List.of());
        run(A, () -> memberships.replace(user, cmd));
        run(A, () -> directory.updateDepartment(new DepartmentUpdateCmd(department, 0L, "RD", 0, "DISABLED")));
        long before = version();
        run(A, () -> memberships.replace(user, cmd));
        assertThat(version()).isEqualTo(before);
        assertThat(as(A, () -> memberships.detail(user).departmentIds())).containsExactly(department);
        run(A, () -> memberships.replace(user, new UserMembershipCmd(null, List.of(), List.of())));
        assertThat(version()).isEqualTo(before + 1);
    }

    private long user(String name) {
        UserCreateCmd cmd = new UserCreateCmd();
        cmd.setUsername(name);
        cmd.setPassword("TestPassword-123!");
        return users.create(cmd);
    }

    private long organization(String code) {
        return directory.createOrganization(new OrganizationCreateCmd(code, code, 0));
    }

    private long department(long organization, String code) {
        return directory.createDepartment(new DepartmentCreateCmd(organization, 0L, code, code, 0));
    }

    private long post(long organization, String code) {
        return directory.createPost(new PostCreateCmd(organization, code, code, 0));
    }

    private long version() {
        return jdbcTemplate.queryForObject("select session_version from lx_sys_tenant where id=9701", Long.class);
    }

    private void ensureTenant(long id, String code) {
        jdbcTemplate.update("insert into lx_sys_tenant(id,tenant_code,tenant_name) values(?,?,?) on conflict(id) do update set status='ACTIVE',session_version=0", id, code, code);
    }
}
