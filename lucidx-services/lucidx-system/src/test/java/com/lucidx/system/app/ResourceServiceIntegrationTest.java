package com.lucidx.system.app;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.ResourceCreateCmd;
import com.lucidx.system.app.service.ResourceCommandService;
import com.lucidx.system.app.service.ResourceQueryService;
import com.lucidx.system.app.service.TenantResourceService;
import com.lucidx.system.app.vo.ResourceVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 资源域端到端验收：树 CRUD 的删除防线、权限池展开、以及按 JWT 过滤的导航树。
 */
@DisplayName("资源域端到端")
class ResourceServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

    private static final LxTenant TENANT_A = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);
    private static final LxTenant PLATFORM = LxTenant.platformWide(1L, "platform", 0L);

    /** 用户菜单闭包：1 MENU + 5 BUTTON + 10 API */
    private static final Set<Long> USER_MENU_CLOSURE =
            Set.of(1200L, 1201L, 1202L, 1203L, 1204L, 1205L,
                    1810L, 1811L, 1812L, 1813L, 1814L, 1815L, 1816L, 1917L, 1918L, 1919L,
                                        1206L, 1207L, 1208L, 1209L, 1210L, 1211L, 1212L, 1920L, 1921L);

    @Autowired
    private ResourceCommandService resourceCommandService;

    @Autowired
    private ResourceQueryService resourceQueryService;

    @Autowired
    private TenantResourceService tenantResourceService;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("truncate table lx_sys_tenant_resource");
        jdbcTemplate.execute("truncate table lx_sys_role_resource");
        jdbcTemplate.update("delete from lx_sys_resource where resource_code like 'it:%'");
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
        List<ResourceVO> roots = resourceQueryService.tree();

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
        assertThatThrownBy(() -> resourceCommandService.create(underButton))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());

        ResourceCreateCmd ok = cmd(1200L, "BUTTON", "T", "it:btn:ok");
        long id = resourceCommandService.create(ok);
        assertThat(id).isPositive();

        assertThatThrownBy(() -> resourceCommandService.create(cmd(1200L, "BUTTON", "T", "it:btn:ok")))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.CONFLICT.getCode());
    }

    @Test
    @DisplayName("删除防线：有子节点或被角色引用都拒绝；叶子可删且清理关系")
    void deleteShouldRespectChildrenAndReferences() {
        assertThatThrownBy(() -> resourceCommandService.delete(1000L))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("子节点");

        jdbcTemplate.update("insert into lx_sys_role_resource (role_id, resource_id) values (1, 1101)");
        assertThatThrownBy(() -> resourceCommandService.delete(1101L))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("角色授权引用");

        long leafId = resourceCommandService.create(cmd(1200L, "BUTTON", "T", "it:btn:leaf"));
        resourceCommandService.delete(leafId);

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_resource where id = ?", Long.class, leafId)).isZero();
        assertThat(flattenIds(resourceQueryService.tree())).doesNotContain(leafId);
    }

    @Test
    @DisplayName("权限池：勾选菜单写时展开；平台专属资源不能授给企业租户")
    void poolGrantShouldExpandAndRejectPlatformOnly() {
        long versionBefore = tenantVersion(9001L);

        int size = tenantResourceService.grant(9001L, List.of(1200L));

        assertThat(size).isEqualTo(USER_MENU_CLOSURE.size());
        assertThat(tenantResourceService.poolResourceIds(9001L))
                .containsExactlyInAnyOrderElementsOf(USER_MENU_CLOSURE);
        assertThat(tenantVersion(9001L)).isEqualTo(versionBefore + 1);

        assertThatThrownBy(() -> tenantResourceService.grant(9001L, List.of(1100L)))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("平台专属");
    }

    @Test
    @DisplayName("导航树：企业租户 = JWT 权限 ∩ 权限池 ∩ scope=T")
    void navShouldFilterByAuthoritiesAndPool() {
        tenantResourceService.grant(9001L, List.of(1200L));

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
            jdbcTemplate.update("update lx_sys_resource set visible = false where id = 1100");
            assertThat(navAs(PLATFORM, "system:tenant:list")).isEmpty();

            List<ResourceVO> nav = navAs(PLATFORM, "system:tenant:list", "system:user:list");
            assertThat(nav).hasSize(1);
            assertThat(flattenIds(nav)).contains(1000L, 1200L).doesNotContain(1100L);

            // 隐藏目录后，其下仍为 visible=true 的菜单不能作为孤儿节点回到导航
            jdbcTemplate.update("update lx_sys_resource set visible = false where id = 1000");
            assertThat(navAs(PLATFORM, "system:user:list")).isEmpty();
        } finally {
            jdbcTemplate.update("update lx_sys_resource set visible = true where id in (1000, 1100)");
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
            return TenantContextHolder.callWith(tenant, resourceQueryService::nav);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static List<Long> flattenIds(List<ResourceVO> nodes) {
        return nodes.stream()
                .flatMap(vo -> java.util.stream.Stream.concat(
                        java.util.stream.Stream.of(vo.getId()),
                        vo.getChildren() == null ? java.util.stream.Stream.empty() : flattenIds(vo.getChildren()).stream()))
                .toList();
    }

    private long tenantVersion(long tenantId) {
        return jdbcTemplate.queryForObject(
                "select session_version from lx_sys_tenant where id = ?", Long.class, tenantId);
    }

    private void ensureTenant(long id, String code, String type) {
        jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name, tenant_type) "
                + "values (?, ?, ?, ?) on conflict (id) do update set tenant_type = excluded.tenant_type",
                id, code, code, type);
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
}
