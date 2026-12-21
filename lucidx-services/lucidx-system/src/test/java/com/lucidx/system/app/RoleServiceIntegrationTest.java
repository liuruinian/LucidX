package com.lucidx.system.app;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.RolePageQuery;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.RoleQueryService;
import com.lucidx.system.app.vo.RoleDiffVO;
import com.lucidx.system.app.vo.RoleVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 角色域端到端验收：重点验证「写时展开」的落库结果与差集预览。
 *
 * <p>资源树来自 Flyway 种子（S3-2）：租户菜单 1100 下挂 3 个按钮 + 6 个接口，
 * 角色菜单 1300 下挂 4 个按钮 + 7 个接口。</p>
 */
@DisplayName("角色域端到端")
class RoleServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

    private static final LxTenant TENANT_A = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);
    private static final LxTenant TENANT_B = LxTenant.of(9002L, "tenant-b", IsolationMode.ROW, 0L);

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

    @Autowired
    private RoleCommandService roleCommandService;

    @Autowired
    private RoleQueryService roleQueryService;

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
        jdbcTemplate.execute("truncate table lx_sys_role_resource");
        jdbcTemplate.execute("truncate table lx_sys_role_scope_organization, lx_sys_role_scope_department, lx_sys_role");
        ensureTenant(9001L, "tenant-a");
        ensureTenant(9002L, "tenant-b");
    }

    @Test
    @DisplayName("建角色：默认 SELF、未授权、非受保护")
    void createShouldStartWithoutResources() {
        long roleId = as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_AUDITOR", "审计员")));

        RoleVO detail = as(TENANT_A, () -> roleQueryService.detail(roleId));
        assertThat(detail.getRoleCode()).isEqualTo("ROLE_AUDITOR");
        assertThat(detail.getDataScope()).isEqualTo("SELF");
        assertThat(detail.getProtectedRole()).isFalse();
        assertThat(detail.getResourceIds()).isEmpty();
    }

    @Test
    @DisplayName("写时展开：勾选租户菜单 → 落库 16 行（1 MENU + 4 BUTTON + 11 API）")
    void assigningMenuShouldPersistWholeSubtree() {
        long roleId = as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
        long versionBefore = tenantVersion(9001L);

        int expanded = as(TENANT_A, () -> roleCommandService.assignResources(roleId, List.of(1100L)));

        assertThat(expanded).isEqualTo(TENANT_MENU_CLOSURE.size());
        assertThat(storedResourceIds(roleId)).isEqualTo(TENANT_MENU_CLOSURE);
        assertThat(tenantVersion(9001L)).as("授权变更必须让旧令牌失效").isEqualTo(versionBefore + 1);
    }

    @Test
    void provisioningRequiresAnExplicitSelectionOutsideTheExistingSystemTree() {
        long roleId = as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营")));

        as(TENANT_A, () -> roleCommandService.assignResources(roleId, List.of(1000L)));
        assertThat(storedResourceIds(roleId)).contains(1100L).doesNotContain(3600L, 3601L, 3610L, 3611L);

        as(TENANT_A, () -> roleCommandService.assignResources(roleId, List.of(3600L)));
        assertThat(storedResourceIds(roleId)).containsExactlyInAnyOrder(3600L, 3601L, 3610L, 3611L);
    }

    @Test
    @DisplayName("重复提交同一份授权：结果不变且不递增会话版本")
    void reassigningSameSetShouldBeIdempotent() {
        long roleId = as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
        as(TENANT_A, () -> roleCommandService.assignResources(roleId, List.of(1100L)));
        long versionAfterFirst = tenantVersion(9001L);

        as(TENANT_A, () -> roleCommandService.assignResources(roleId, List.of(1100L, 1101L)));

        assertThat(tenantVersion(9001L)).isEqualTo(versionAfterFirst);
        assertThat(storedResourceIds(roleId)).isEqualTo(TENANT_MENU_CLOSURE);
    }

    @Test
    @DisplayName("差集预览：与落库使用同一套展开逻辑")
    void previewShouldMatchExpansion() {
        long roleId = as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
        as(TENANT_A, () -> roleCommandService.assignResources(roleId, List.of(1100L)));

        RoleDiffVO diff = as(TENANT_A, () -> roleCommandService.previewResources(roleId, List.of(1300L)));

        assertThat(diff.getAdded()).containsExactlyInAnyOrderElementsOf(ROLE_MENU_CLOSURE);
        assertThat(diff.getRemoved()).containsExactlyInAnyOrderElementsOf(TENANT_MENU_CLOSURE);
        assertThat(diff.getTotal()).isEqualTo(ROLE_MENU_CLOSURE.size());

        // 预览不落库
        assertThat(storedResourceIds(roleId)).isEqualTo(TENANT_MENU_CLOSURE);
    }

    @Test
    @DisplayName("同租户角色编码唯一")
    void duplicateRoleCodeShouldConflict() {
        as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营")));

        assertThatThrownBy(() -> as(TENANT_A,
            () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营二号"))))
            .isInstanceOf(ServiceException.class)
            .extracting(e -> ((ServiceException) e).getCode())
            .isEqualTo(ErrorCode.CONFLICT.getCode());
    }

    @Test
    @DisplayName("受保护角色不可删除")
    void protectedRoleShouldNotBeDeleted() {
        jdbcTemplate.update("insert into lx_sys_role (id, tenant_id, role_code, role_name, data_scope, "
            + "protected, status) values (9301, 9001, 'ROLE_ADMIN', '管理员', 'ALL', true, 'ACTIVE')");

        assertThatThrownBy(() -> as(TENANT_A, () -> {
            roleCommandService.delete(9301L);
            return null;
        })).isInstanceOf(ServiceException.class)
            .extracting(e -> ((ServiceException) e).getCode())
            .isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
    }

    @Test
    @DisplayName("删除角色：授权快照一并清理，编码可复用")
    void deleteShouldClearAuthorizations() {
        long roleId = as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
        as(TENANT_A, () -> roleCommandService.assignResources(roleId, List.of(1100L)));
        long versionBefore = tenantVersion(9001L);

        as(TENANT_A, () -> {
            roleCommandService.delete(roleId);
            return null;
        });

        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from lx_sys_role_resource where role_id = ?", Long.class, roleId)).isZero();
        assertThat(tenantVersion(9001L)).isEqualTo(versionBefore + 1);

        long recreated = as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
        assertThat(as(TENANT_A, () -> roleQueryService.resourceIds(recreated))).isEmpty();
    }

    @Test
    @DisplayName("跨租户：看不见、也授不了别人的角色")
    void otherTenantShouldNotTouchRole() {
        long roleA = as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营")));

        assertThatThrownBy(() -> as(TENANT_B, () -> roleQueryService.detail(roleA)))
            .isInstanceOf(ServiceException.class)
            .extracting(e -> ((ServiceException) e).getCode())
            .isEqualTo(ErrorCode.NOT_FOUND.getCode());

        assertThatThrownBy(() -> as(TENANT_B,
            () -> roleCommandService.assignResources(roleA, List.of(1100L))))
            .isInstanceOf(ServiceException.class);
        assertThat(storedResourceIds(roleA)).isEmpty();
    }

    @Test
    @DisplayName("分页只看本租户")
    void pageShouldStayInTenant() {
        as(TENANT_A, () -> roleCommandService.create(roleCmd("ROLE_OPS", "运营")));
        as(TENANT_B, () -> roleCommandService.create(roleCmd("ROLE_SALES", "销售")));

        assertThat(as(TENANT_A, () -> roleQueryService.page(new RolePageQuery()).total())).isEqualTo(1L);

        RolePageQuery query = new RolePageQuery();
        query.setKeyword("sales");
        assertThat(as(TENANT_B, () -> roleQueryService.page(query).total())).isEqualTo(1L);
        assertThat(as(TENANT_A, () -> roleQueryService.page(query).total())).isZero();
    }

    private Set<Long> storedResourceIds(long roleId) {
        return Set.copyOf(jdbcTemplate.queryForList(
            "select resource_id from lx_sys_role_resource where role_id = ?", Long.class, roleId));
    }

    private long tenantVersion(long tenantId) {
        return jdbcTemplate.queryForObject(
            "select session_version from lx_sys_tenant where id = ?", Long.class, tenantId);
    }

    private void ensureTenant(long id, String code) {
        jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name) values (?, ?, ?) "
            + "on conflict (id) do nothing", id, code, code);
    }
}
