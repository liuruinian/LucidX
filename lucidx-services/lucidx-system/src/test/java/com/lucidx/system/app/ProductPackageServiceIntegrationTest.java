package com.lucidx.system.app;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.app.dto.ProductPackageCreateCmd;
import com.lucidx.system.app.dto.ProductPackageImpactCmd;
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
import org.springframework.beans.factory.annotation.Autowired;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 产品包 + 租户套餐 + 权限池 + 角色授权收敛端到端验收。
 */
@DisplayName("产品包与租户套餐端到端")
class ProductPackageServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

    /** 用户菜单闭包：1 MENU + 5 BUTTON + 10 API */
    private static final Set<Long> USER_CLOSURE =
            Set.of(1200L, 1201L, 1202L, 1203L, 1204L, 1205L, 1810L, 1811L, 1812L, 1813L, 1814L, 1815L, 1816L,
                    1917L, 1918L, 1919L, 1206L, 1207L, 1208L, 1209L, 1210L, 1211L, 1212L, 1920L, 1921L);

    /** 角色菜单闭包：1 MENU + 4 BUTTON + 7 API */
    private static final Set<Long> ROLE_CLOSURE =
            Set.of(1300L, 1301L, 1302L, 1303L, 1304L, 1820L, 1821L, 1822L, 1823L, 1824L, 1825L, 1826L);

    /** 字典菜单闭包：1 MENU + 3 BUTTON + 13 API */
    private static final Set<Long> DICT_CLOSURE = Set.of(
            1500L, 1501L, 1502L, 1503L,
            1840L, 1841L, 1842L, 1843L, 1844L, 1845L, 1846L, 1847L, 1848L, 1849L, 1850L, 1851L, 1852L);

    @Autowired
    private ProductPackageCommandService productPackageCommandService;

    @Autowired
    private ProductPackageQueryService productPackageQueryService;

    @Autowired
    private TenantPackageService tenantPackageService;

    @Autowired
    private TenantResourceService tenantResourceService;

    @Autowired
    private TenantQueryService tenantQueryService;

    @Autowired
    private ResourceCommandService resourceCommandService;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("truncate table lx_sys_product_package_resource");
        jdbcTemplate.execute("truncate table lx_sys_product_package");
        jdbcTemplate.execute("truncate table lx_sys_user_role");
        jdbcTemplate.execute("truncate table lx_sys_role_resource");
        jdbcTemplate.execute("truncate table lx_sys_role_scope_organization, lx_sys_role_scope_department, lx_sys_role");
        jdbcTemplate.execute("truncate table lx_sys_tenant_resource");
        ensureTenant(1L, "platform", "平台租户", "PLATFORM");
        ensureTenant(9401L, "pkg-tenant-a", "租户A", "ENTERPRISE");
        ensureTenant(9402L, "pkg-tenant-b", "租户B", "ENTERPRISE");
    }

    @Test
    @DisplayName("新建：DIR/MENU/BUTTON/API 均可勾选并持久化为显式快照，平台专属资源被拒绝")
    void createShouldPersistExactTenantScopeSelectionAndRejectPlatformOnly() {
        long packageId = createPackage("all_tenant_plan", "企业全能版",
                List.of(1000L, 1200L, 1201L, 1810L));

        ProductPackageVO detail = productPackageQueryService.detail(packageId);
        assertThat(detail.getResourceIds()).containsExactly(1000L, 1200L, 1201L, 1810L);
        assertThat(detail.getTotalResourceCount()).isEqualTo(4);
        assertThat(detail.getMenuCount()).isEqualTo(2);
        assertThat(detail.getButtonCount()).isEqualTo(1);
        assertThat(detail.getApiCount()).isEqualTo(1);

        // 单独勾选按钮 / 接口也允许（不强制级联父菜单）
        long buttonOnlyPackage = createPackage("button_only_plan", "按钮版", List.of(1201L));
        assertThat(productPackageQueryService.detail(buttonOnlyPackage).getResourceIds())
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
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.CONFLICT.getCode());
        assertThatThrownBy(() -> createPackage("another_code", "企业全能版", List.of(1200L)))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.CONFLICT.getCode());
    }

    @Test
    @DisplayName("绑定套餐：写入 PACKAGE 池、保留 MANUAL、清理超权角色授权并递增会话版本；重复绑定幂等")
    void bindShouldSyncPackagePoolKeepManualCleanRolesAndBumpVersion() {
        long packageId = createPackage("user_plan", "用户版", List.copyOf(USER_CLOSURE));
        int manualCount = tenantResourceService.grant(9401L, List.of(1500L));
        assertThat(manualCount).isEqualTo(DICT_CLOSURE.size());
        assertThat(tenantVersion(9401L)).isEqualTo(1L);

        insertRole(9701L, 9401L);
        insertRoleResources(9701L, union(USER_CLOSURE, ROLE_CLOSURE));

        TenantPackagePreviewVO preview = tenantPackageService.preview(9401L, bindCmd(packageId));
        assertThat(preview.getAddedCount()).isEqualTo(USER_CLOSURE.size());
        assertThat(preview.getRemovedCount()).isZero();
        assertThat(preview.getEffectivePoolCount()).isEqualTo(USER_CLOSURE.size() + DICT_CLOSURE.size());
        assertThat(preview.getRoleGrantsToRevoke()).isEqualTo(ROLE_CLOSURE.size());
        assertThat(preview.getRolesAffected()).isEqualTo(1L);
        assertThat(preview.isSessionInvalidated()).isTrue();
        assertThat(tenantVersion(9401L)).as("预览不修改会话版本").isEqualTo(1L);

        TenantPackagePreviewVO result = tenantPackageService.bind(9401L, bindCmd(packageId));
        assertThat(result.getAddedCount()).isEqualTo(USER_CLOSURE.size());
        assertThat(result.getRoleGrantsToRevoke()).isEqualTo(ROLE_CLOSURE.size());
        assertThat(result.isSessionInvalidated()).isTrue();
        assertThat(tenantVersion(9401L)).isEqualTo(2L);

        TenantPackageConfigVO config = tenantPackageService.config(9401L);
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
        TenantPackagePreviewVO repeat = tenantPackageService.bind(9401L, bindCmd(packageId));
        assertThat(repeat.getAddedCount()).isZero();
        assertThat(repeat.getRemovedCount()).isZero();
        assertThat(repeat.getRoleGrantsToRevoke()).isZero();
        assertThat(repeat.isSessionInvalidated()).isFalse();
        assertThat(tenantVersion(9401L)).isEqualTo(2L);

        TenantVO tenant = tenantQueryService.detail(9401L);
        assertThat(tenant.getPackageId()).isEqualTo(packageId);
        assertThat(tenant.getPackageName()).isEqualTo("用户版");
    }

    @Test
    @DisplayName("产品包修改：预览与落库一致，自动同步已绑定租户并只清理该租户超权角色授权")
    void updatePackageShouldSyncBoundTenantsAndPreviewMatches() {
        long packageId = createPackage("user_plan", "用户版", List.copyOf(USER_CLOSURE));
        tenantPackageService.bind(9401L, bindCmd(packageId));
        long versionBefore = tenantVersion(9401L);

        insertRole(9702L, 9401L);
        insertRoleResources(9702L, union(USER_CLOSURE, ROLE_CLOSURE));
        insertRole(9703L, 9402L);
        jdbcTemplate.update("insert into lx_sys_role_resource (role_id, resource_id) values (9703, 1200)");

        ProductPackageImpactCmd previewCmd = new ProductPackageImpactCmd();
        previewCmd.setPackageId(packageId);
        previewCmd.setResourceIds(List.copyOf(ROLE_CLOSURE));
        ProductPackageImpactVO preview = productPackageQueryService.previewImpact(previewCmd);
        assertThat(preview.getAddedResources()).hasSize(ROLE_CLOSURE.size());
        assertThat(preview.getRemovedResources()).hasSize(USER_CLOSURE.size());
        assertThat(preview.getAffectedTenants()).isEqualTo(1L);
        assertThat(preview.getRoleGrantsToRevoke()).isEqualTo(USER_CLOSURE.size());
        assertThat(preview.getRolesAffected()).isEqualTo(1L);
        assertThat(preview.getSessionInvalidatedTenants()).isEqualTo(1L);
        assertThat(preview.isChanged()).isTrue();
        assertThat(productPackageQueryService.detail(packageId).getResourceIds())
                .containsExactlyInAnyOrderElementsOf(USER_CLOSURE);
        assertThat(tenantVersion(9401L)).isEqualTo(versionBefore);

        ProductPackageUpdateCmd update = new ProductPackageUpdateCmd();
        update.setId(packageId);
        update.setPackageName("角色版");
        update.setRemark("切换菜单");
        update.setResourceIds(List.copyOf(ROLE_CLOSURE));
        ProductPackageImpactVO applied = productPackageCommandService.update(update);
        assertThat(applied.getAddedCount()).isEqualTo(preview.getAddedCount());
        assertThat(applied.getRemovedCount()).isEqualTo(preview.getRemovedCount());
        assertThat(applied.getRoleGrantsToRevoke()).isEqualTo(preview.getRoleGrantsToRevoke());
        assertThat(applied.getAffectedTenants()).isEqualTo(1L);
        assertThat(applied.isChanged()).isTrue();

        assertThat(productPackageQueryService.detail(packageId).getPackageName()).isEqualTo("角色版");
        assertThat(tenantPackageService.config(9401L).getPackageResourceIds())
                .containsExactlyInAnyOrderElementsOf(ROLE_CLOSURE);
        assertThat(roleResourceIds(9702L)).containsExactlyInAnyOrderElementsOf(ROLE_CLOSURE);
        assertThat(roleResourceIds(9703L)).as("未绑定租户不受影响").containsExactly(1200L);
        assertThat(tenantVersion(9401L)).isEqualTo(versionBefore + 1);

        // 未绑定租户 B 的权限池不受影响
        assertThat(tenantResourceService.poolResourceIds(9402L)).isEmpty();
    }

    @Test
    @DisplayName("清空套餐：仅回收 PACKAGE、保留 MANUAL、清理超权角色授权；绑定期间禁止删除套餐")
    void clearPackageShouldKeepManualAndDeletingBoundPackageShouldReject() {
        long packageId = createPackage("user_plan", "用户版", List.copyOf(USER_CLOSURE));
        tenantResourceService.grant(9401L, List.of(1500L));
        tenantPackageService.bind(9401L, bindCmd(packageId));
        insertRole(9704L, 9401L);
        insertRoleResources(9704L, union(USER_CLOSURE, ROLE_CLOSURE));
        long versionBefore = tenantVersion(9401L);

        assertThatThrownBy(() -> productPackageCommandService.delete(packageId))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("绑定");

        TenantPackageBindCmd clear = new TenantPackageBindCmd();
        clear.setPackageId(null);
        TenantPackagePreviewVO cleared = tenantPackageService.bind(9401L, clear);
        assertThat(cleared.getAddedCount()).isZero();
        assertThat(cleared.getRemovedCount()).isEqualTo(USER_CLOSURE.size());
        assertThat(cleared.getEffectivePoolCount()).isEqualTo(DICT_CLOSURE.size());
        assertThat(cleared.getRoleGrantsToRevoke())
                .isEqualTo(USER_CLOSURE.size() + ROLE_CLOSURE.size());
        assertThat(cleared.isSessionInvalidated()).isTrue();
        assertThat(tenantVersion(9401L)).isEqualTo(versionBefore + 1);

        TenantPackageConfigVO config = tenantPackageService.config(9401L);
        assertThat(config.getPackageId()).isNull();
        assertThat(config.getPackageName()).isNull();
        assertThat(config.getPackageResourceIds()).isEmpty();
        assertThat(config.getManualResourceIds()).containsExactlyInAnyOrderElementsOf(DICT_CLOSURE);
        assertThat(config.getEffectiveResourceIds()).containsExactlyInAnyOrderElementsOf(DICT_CLOSURE);
        assertThat(sourceCount(9401L, "PACKAGE")).isZero();
        assertThat(sourceCount(9401L, "MANUAL")).isEqualTo(DICT_CLOSURE.size());
        assertThat(roleResourceIds(9704L)).isEmpty();

        productPackageCommandService.delete(packageId);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_product_package where id = ?", Long.class, packageId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_product_package_resource where package_id = ?",
                Long.class, packageId)).isZero();
    }

    @Test
    @DisplayName("手工权限池：只替换 MANUAL 行并保留 PACKAGE 行，回收时按有效池清理角色授权")
    void manualGrantShouldPreservePackageRows() {
        long packageId = createPackage("role_plan", "角色版", List.copyOf(ROLE_CLOSURE));
        tenantPackageService.bind(9401L, bindCmd(packageId));
        long versionAfterBind = tenantVersion(9401L);

        int count = tenantResourceService.grant(9401L, List.of(1200L));
        assertThat(count).isEqualTo(ROLE_CLOSURE.size() + USER_CLOSURE.size());
        assertThat(sourceCount(9401L, "PACKAGE")).isEqualTo(ROLE_CLOSURE.size());
        assertThat(sourceCount(9401L, "MANUAL")).isEqualTo(USER_CLOSURE.size());
        assertThat(tenantVersion(9401L)).isEqualTo(versionAfterBind + 1);

        // 手工清空：PACKAGE 仍保留
        int afterClear = tenantResourceService.grant(9401L, List.of());
        assertThat(afterClear).isEqualTo(ROLE_CLOSURE.size());
        assertThat(tenantResourceService.poolResourceIds(9401L))
                .containsExactlyInAnyOrderElementsOf(ROLE_CLOSURE);
        assertThat(sourceCount(9401L, "MANUAL")).isZero();
        assertThat(sourceCount(9401L, "PACKAGE")).isEqualTo(ROLE_CLOSURE.size());

        // 平台租户不可配置产品包
        assertThatThrownBy(() -> tenantPackageService.bind(1L, bindCmd(packageId)))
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
        long menuId = resourceCommandService.create(createMenu);
        long packageId = createPackage("it_pkg_ref", "引用保护测试", List.of(menuId));
        try {
            assertThatThrownBy(() -> resourceCommandService.delete(menuId))
                    .isInstanceOf(ServiceException.class)
                    .hasMessageContaining("产品包引用");

            productPackageCommandService.delete(packageId);
            resourceCommandService.delete(menuId);
            assertThat(jdbcTemplate.queryForObject(
                    "select count(*) from lx_sys_resource where id = ?", Long.class, menuId)).isZero();
        } finally {
            jdbcTemplate.update("delete from lx_sys_product_package_resource where resource_id = ?", menuId);
            jdbcTemplate.update("delete from lx_sys_product_package_resource where package_id = ?", packageId);
            jdbcTemplate.update("delete from lx_sys_product_package where id = ?", packageId);
            jdbcTemplate.update("delete from lx_sys_resource where id = ?", menuId);
        }
    }

    private long createPackage(String code, String name, List<Long> resourceIds) {
        ProductPackageCreateCmd cmd = new ProductPackageCreateCmd();
        cmd.setPackageCode(code);
        cmd.setPackageName(name);
        cmd.setRemark("集成测试");
        cmd.setResourceIds(resourceIds);
        return productPackageCommandService.create(cmd);
    }

    private static TenantPackageBindCmd bindCmd(Long packageId) {
        TenantPackageBindCmd cmd = new TenantPackageBindCmd();
        cmd.setPackageId(packageId);
        return cmd;
    }

    private void ensureTenant(long id, String code, String name, String type) {
        jdbcTemplate.update("delete from lx_sys_tenant where id = ? or tenant_code = ?", id, code);
        jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name, tenant_type, "
                        + "isolation_mode, status, session_version) values (?, ?, ?, ?, 'ROW', 'ACTIVE', 0)",
                id, code, name, type);
    }

    private void insertRole(long roleId, long tenantId) {
        jdbcTemplate.update("insert into lx_sys_role (id, tenant_id, role_code, role_name, data_scope, "
                        + "protected, status) values (?, ?, ?, ?, 'SELF', false, 'ACTIVE')",
                roleId, tenantId, "ROLE_" + roleId, "测试角色" + roleId);
    }

    private void insertRoleResources(long roleId, Set<Long> resourceIds) {
        for (Long resourceId : resourceIds) {
            jdbcTemplate.update("insert into lx_sys_role_resource (role_id, resource_id) values (?, ?)",
                    roleId, resourceId);
        }
    }

    private Set<Long> roleResourceIds(long roleId) {
        return new HashSet<>(jdbcTemplate.queryForList(
                "select resource_id from lx_sys_role_resource where role_id = ?", Long.class, roleId));
    }

    private long sourceCount(long tenantId, String source) {
        return jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_tenant_resource where tenant_id = ? and grant_source = ?",
                Long.class, tenantId, source);
    }

    private long tenantVersion(long tenantId) {
        return jdbcTemplate.queryForObject(
                "select session_version from lx_sys_tenant where id = ?", Long.class, tenantId);
    }

    private static Set<Long> union(Set<Long> first, Set<Long> second) {
        Set<Long> result = new HashSet<>(first);
        result.addAll(second);
        return result;
    }
}
