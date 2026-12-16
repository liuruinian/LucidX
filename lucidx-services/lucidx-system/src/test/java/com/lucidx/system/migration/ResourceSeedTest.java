package com.lucidx.system.migration;

import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 资源树种子验收：整棵树落库、按钮与接口共享同一个 perms、重复执行无副作用。
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("资源树种子")
class ResourceSeedTest {

    private SimpleDriverDataSource dataSource;
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        dataSource = new SimpleDriverDataSource(
                new org.postgresql.Driver(),
                LxPostgresContainer.jdbcUrl(),
                LxPostgresContainer.username(),
                LxPostgresContainer.password());
        jdbcTemplate = new JdbcTemplate(dataSource);

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load();
        flyway.clean();
        flyway.migrate();
    }

    @Test
    @DisplayName("一棵树：1 DIR + 7 MENU + 27 BUTTON + 70 API")
    void shouldSeedWholeTree() {
        assertThat(countByType("DIR")).isEqualTo(1L);
        assertThat(countByType("MENU")).isEqualTo(7L);
        assertThat(countByType("BUTTON")).isEqualTo(27L);
        assertThat(countByType("API")).isEqualTo(70L);
    }

    @Test
    @DisplayName("层级正确：菜单挂在 DIR 下，按钮与 API 挂在各自菜单下")
    void parentRelationsShouldBeConsistent() {
        List<Map<String, Object>> menus = jdbcTemplate.queryForList(
                "select id, parent_id from lx_sys_resource where resource_type = 'MENU'");
        assertThat(menus).allSatisfy(menu -> assertThat(((Number) menu.get("parent_id")).longValue()).isEqualTo(1000L));

        Long orphanChildren = jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_resource r "
                        + "where r.resource_type in ('BUTTON', 'API') "
                        + "and not exists (select 1 from lx_sys_resource p where p.id = r.parent_id and p.resource_type = 'MENU')",
                Long.class);
        assertThat(orphanChildren).as("按钮与 API 必须挂在菜单下").isZero();
    }

    @Test
    @DisplayName("权限口径统一：每个按钮的 perms 都能找到同 perms 的 API 行")
    void everyButtonPermissionShouldHaveApiRow() {
        Long buttonsWithoutApi = jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_resource b "
                        + "where b.resource_type = 'BUTTON' and b.perms is not null "
                        + "and not exists (select 1 from lx_sys_resource a "
                        + "  where a.resource_type = 'API' and a.perms = b.perms)",
                Long.class);

        assertThat(buttonsWithoutApi)
                .as("有按钮无接口权限是设计 2.5 要避免的结构性问题")
                .isZero();
    }

    @Test
    @DisplayName("平台专属 vs 租户可用：租户管理为 P，其余菜单为 T")
    void scopeShouldSeparatePlatformAndTenant() {
        assertThat(scopeOf("system:tenant:list")).isEqualTo("P");
        assertThat(scopeOf("system:user:list")).isEqualTo("T");
        assertThat(scopeOf("system:role:list")).isEqualTo("T");
        assertThat(scopeOf("system:menu:list")).isEqualTo("T");
        assertThat(scopeOf("system:dict:list")).isEqualTo("T");
        assertThat(scopeOf("system:apikey:list")).isEqualTo("T");
        assertThat(scopeOf("system:package:list")).isEqualTo("P");
    }

    @Test
    @DisplayName("产品包管理种子：菜单/按钮/API 均为平台专属并挂载正确父节点")
    void productPackageSeedShouldBePlatformOnly() {
        Map<String, Object> menu = jdbcTemplate.queryForMap(
                "select parent_id, resource_type, scope, perms, route_path, component "
                        + "from lx_sys_resource where id = 1700");
        assertThat(((Number) menu.get("parent_id")).longValue()).isEqualTo(1000L);
        assertThat(menu.get("resource_type")).isEqualTo("MENU");
        assertThat(menu.get("scope")).isEqualTo("P");
        assertThat(menu.get("perms")).isEqualTo("system:package:list");
        assertThat(menu.get("route_path")).isEqualTo("/system/package");
        assertThat(menu.get("component")).isEqualTo("system/package/index");

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_resource where parent_id = 1700 and resource_type = 'BUTTON' "
                        + "and scope = 'P'", Long.class)).isEqualTo(3L);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_resource where parent_id = 1700 and resource_type = 'API' "
                        + "and scope = 'P'", Long.class)).isEqualTo(7L);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_resource where resource_code = 'system:tenant:assign-package' "
                        + "and scope = 'P'", Long.class)).isEqualTo(1L);
    }

    @Test
    @DisplayName("菜单管理种子：名称/路由/组件/编码/权限/API 路径统一为菜单语义")
    void menuManagementSeedShouldUseMenuNaming() {
        Map<String, Object> menu = jdbcTemplate.queryForMap(
                "select resource_code, resource_name, perms, route_path, component "
                        + "from lx_sys_resource where id = 1400");
        assertThat(menu.get("resource_code")).isEqualTo("system:menu:list");
        assertThat(menu.get("resource_name")).isEqualTo("菜单管理");
        assertThat(menu.get("perms")).isEqualTo("system:menu:list");
        assertThat(menu.get("route_path")).isEqualTo("/system/menu");
        assertThat(menu.get("component")).isEqualTo("system/menu/index");

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_resource where api_pattern like '/system/menu%'",
                Long.class)).isEqualTo(5L);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_resource where resource_code like 'system:resource%'",
                Long.class)).isZero();
    }

    @Test
    @DisplayName("种子可重复执行：再跑一遍行数不变")
    void seedShouldBeIdempotent() throws Exception {
        long before = countAll();

        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/R__resource_seed.sql"));
        }

        assertThat(countAll()).isEqualTo(before);
    }

    private long countByType(String resourceType) {
        return jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_resource where resource_type = ?", Long.class, resourceType);
    }

    private long countAll() {
        return jdbcTemplate.queryForObject("select count(*) from lx_sys_resource", Long.class);
    }

    private String scopeOf(String resourceCode) {
        return jdbcTemplate.queryForObject(
                "select scope from lx_sys_resource where resource_code = ?", String.class, resourceCode);
    }
}
