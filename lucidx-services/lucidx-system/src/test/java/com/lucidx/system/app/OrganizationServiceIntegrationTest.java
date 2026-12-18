package com.lucidx.system.app;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.*;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.service.TenantCommandService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrganizationServiceIntegrationTest extends AbstractPersistenceIntegrationTest {
    private static final LxTenant A = LxTenant.of(9601L, "org-a", IsolationMode.ROW, 0L);
    private static final LxTenant B = LxTenant.of(9602L, "org-b", IsolationMode.ROW, 0L);
    @Autowired
    private OrganizationCommandService commands;
    @Autowired
    private OrganizationQueryService queries;
    @Autowired
    private TenantCommandService tenants;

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
        ensureTenant(9601L, "org-a");
        ensureTenant(9602L, "org-b");
    }

    @Test
    void organizationCrudShouldBeTenantScopedAndCaseInsensitive() {
        long id = as(A, () -> organization("HQ", "研发总部"));
        as(B, () -> organization("hq", "另一企业总部"));
        assertThatThrownBy(() -> as(A, () -> organization("hq", "重复"))).isInstanceOf(ServiceException.class);
        OrganizationPageQuery query = new OrganizationPageQuery();
        query.setKeyword("hQ");
        assertThat(as(A, () -> queries.organizations(query).total())).isEqualTo(1L);
        assertThat(as(B, () -> queries.organizations(query).records().getFirst().organizationName())).isEqualTo("另一企业总部");
        run(A, () -> commands.updateOrganization(new OrganizationUpdateCmd(id, "新总部", 1, null)));
        assertThat(as(A, () -> queries.organization(id).organizationName())).isEqualTo("新总部");
        assertThat(version()).isZero();
        run(A, () -> commands.deleteOrganization(id));
        assertThatThrownBy(() -> as(A, () -> queries.organization(id))).isInstanceOf(ServiceException.class);
        as(A, () -> organization("HQ", "编码可复用"));
    }

    @Test
    void departmentTreeShouldRejectCyclesAndReferencesAndKeepNoopIdempotent() {
        long organization = as(A, () -> organization("HQ", "总部"));
        long root = as(A, () -> department(organization, 0L, "RD", "研发"));
        long child = as(A, () -> department(organization, root, "QA", "测试"));
        assertThat(as(A, () -> queries.departmentTree(organization).getFirst().children().getFirst().id())).isEqualTo(child);
        assertThatThrownBy(() -> run(A, () -> commands.deleteDepartment(root))).hasMessageContaining("测试");
        assertThatThrownBy(() -> run(A, () -> commands.updateDepartment(new DepartmentUpdateCmd(root, child, "研发", 0, null))))
            .isInstanceOf(ServiceException.class).hasMessageContaining("循环");
        assertThat(version()).isZero();
        run(A, () -> commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "测试", 0, "ACTIVE")));
        assertThat(version()).isEqualTo(1L);
        run(A, () -> commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "测试", 0, "ACTIVE")));
        run(A, () -> commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "质量测试", 5, null)));
        assertThat(version()).isEqualTo(1L);
        run(A, () -> commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "质量测试", 5, "DISABLED")));
        run(A, () -> commands.updateDepartment(new DepartmentUpdateCmd(child, 0L, "质量测试", 5, "DISABLED")));
        assertThat(version()).isEqualTo(2L);
        assertThatThrownBy(() -> run(A, () -> commands.deleteOrganization(organization))).hasMessageContaining("研发");
    }

    @Test
    void departmentCannotUseParentFromAnotherOrganization() {
        long first = as(A, () -> organization("ONE", "组织一"));
        long second = as(A, () -> organization("TWO", "组织二"));
        long parent = as(A, () -> department(first, 0L, "RD", "研发"));
        assertThatThrownBy(() -> as(A, () -> department(second, parent, "QA", "跨组织部门")))
            .isInstanceOf(ServiceException.class).hasMessageContaining("同一组织");
    }

    @Test
    void postCrudAndStatusShouldKeepOrganizationAndVersion() {
        long organization = as(A, () -> organization("HQ", "总部"));
        long post = as(A, () -> commands.createPost(new PostCreateCmd(organization, "ENG", "工程师", 0)));
        assertThatThrownBy(() -> as(A, () -> commands.createPost(new PostCreateCmd(organization, "eng", "重复岗位", 0))))
            .isInstanceOf(ServiceException.class);
        run(A, () -> commands.updatePost(new PostUpdateCmd(post, "高级工程师", 2, "DISABLED")));
        run(A, () -> commands.updatePost(new PostUpdateCmd(post, "高级工程师", 2, "DISABLED")));
        assertThat(version()).isEqualTo(1L);
        assertThat(as(A, () -> queries.posts(new PostPageQuery()).records().getFirst().postName())).isEqualTo("高级工程师");
        assertThatThrownBy(() -> run(A, () -> commands.deleteOrganization(organization))).hasMessageContaining("高级工程师");
        run(A, () -> commands.deletePost(post));
        run(A, () -> commands.deleteOrganization(organization));
    }

    @Test
    void foreignTenantAndPlatformWideWritesShouldBeRejected() {
        long organization = as(A, () -> organization("HQ", "总部"));
        long department = as(A, () -> department(organization, 0L, "RD", "研发"));
        long post = as(A, () -> commands.createPost(new PostCreateCmd(organization, "ENG", "工程师", 0)));
        assertThatThrownBy(() -> as(B, () -> queries.organization(organization))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> as(B, () -> department(organization, 0L, "QA", "测试"))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> run(B, () -> commands.deleteDepartment(department))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> run(B, () -> commands.deletePost(post))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> as(LxTenant.platformWide(1L, "platform", 0L), () -> organization("BAD", "错误")))
            .isInstanceOf(ServiceException.class);
    }

    @Test
    void disabledOrganizationsAndAncestorsShouldRejectNewAssignments() {
        long organization = as(A, () -> organization("HQ", "总部"));
        run(A, () -> commands.updateOrganization(new OrganizationUpdateCmd(organization, "总部", 0, "DISABLED")));
        assertThatThrownBy(() -> as(A, () -> department(organization, 0L, "RD", "研发"))).hasMessageContaining("停用");
        assertThatThrownBy(() -> as(A, () -> commands.createPost(new PostCreateCmd(organization, "ENG", "工程师", 0))))
            .hasMessageContaining("停用");
        run(A, () -> commands.updateOrganization(new OrganizationUpdateCmd(organization, "总部", 0, "ACTIVE")));
        long parent = as(A, () -> department(organization, 0L, "RD", "研发"));
        long child = as(A, () -> department(organization, parent, "QA", "测试"));
        run(A, () -> commands.updateDepartment(new DepartmentUpdateCmd(parent, 0L, "研发", 0, "DISABLED")));
        assertThatThrownBy(() -> as(A, () -> department(organization, child, "SUB", "下级"))).hasMessageContaining("停用");
    }

    @Test
    void concurrentMovesShouldNotCreateCycle() throws Exception {
        long organization = as(A, () -> organization("HQ", "总部"));
        long first = as(A, () -> department(organization, 0L, "ONE", "部门一"));
        long second = as(A, () -> department(organization, 0L, "TWO", "部门二"));
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> move(start, first, second, "部门一"));
            var b = executor.submit(() -> move(start, second, first, "部门二"));
            start.countDown();
            assertThat((a.get(20, TimeUnit.SECONDS) ? 1 : 0) + (b.get(20, TimeUnit.SECONDS) ? 1 : 0)).isEqualTo(1);
        }
        assertThat(as(A, () -> queries.departmentTree(organization))).hasSize(1);
    }

    @Test
    void tenantDeletionShouldRejectOrganizationReferences() {
        long organization = as(A, () -> organization("HQ", "总部"));
        assertThatThrownBy(() -> run(A, () -> tenants.delete(9601L))).hasMessageContaining("总部");
        run(A, () -> commands.deleteOrganization(organization));
        run(A, () -> tenants.delete(9601L));
    }

    private boolean move(CountDownLatch start, long id, long parent, String name) throws Exception {
        start.await();
        try {
            run(A, () -> commands.updateDepartment(new DepartmentUpdateCmd(id, parent, name, 0, null)));
            return true;
        } catch (ServiceException error) {
            if (error.getCode() != ErrorCode.PARAM_INVALID.getCode()) throw error;
            return false;
        }
    }

    private long organization(String code, String name) {
        return commands.createOrganization(new OrganizationCreateCmd(code, name, 0));
    }

    private long department(long organization, Long parent, String code, String name) {
        return commands.createDepartment(new DepartmentCreateCmd(organization, parent, code, name, 0));
    }

    private long version() {
        return jdbcTemplate.queryForObject("select session_version from lx_sys_tenant where id=9601", Long.class);
    }

    private void ensureTenant(long id, String code) {
        jdbcTemplate.update("insert into lx_sys_tenant(id,tenant_code,tenant_name) values(?,?,?) on conflict(id) do update set status='ACTIVE',session_version=0", id, code, code);
    }
}
