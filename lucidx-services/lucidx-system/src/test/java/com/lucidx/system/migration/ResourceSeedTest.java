package com.lucidx.system.migration;
import java.sql.Connection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.lucidx.common.permission.BusinessResources;
import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.system.domain.model.entity.UserFields;
import com.lucidx.test.support.container.LxPostgresContainer;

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
    @DisplayName("基础资源及各已注册业务切片都必须完整，不能含额外未登记资源")
    void shouldSeedWholeTree() {
        var catalog = BusinessDeclarations.catalog();
        long fieldCount = catalog.stream()
            .mapToLong(slice -> slice.fields().size())
            .sum();
        assertThat(countByType("DIR")).isEqualTo(2L);
        assertThat(countByType("MENU")).isEqualTo(14L + catalog.size());
        assertThat(countByType("BUTTON")).isEqualTo(52L + 3L * catalog.size() + 3L * fieldCount);
        assertThat(countByType("API")).isEqualTo(105L + 5L * catalog.size());

        for (var slice : catalog) {
            int additional = "system:asset".equals(slice.prefix()) ? 4 : 0;
            assertThat(jdbcTemplate.queryForList("""
                select resource_code from lx_sys_resource
                where (id = ? or parent_id = ?) and scope = 'T'
                """, String.class, slice.menuId(), slice.menuId()))
                .hasSize(9 + 3 * slice.fields().size() + additional)
                .contains(slice.prefix() + ":list", slice.prefix() + ":create", slice.prefix() + ":update", slice.prefix() + ":delete");
        }
    }

    @Test
    @DisplayName("层级正确：菜单挂在 DIR 下，按钮与 API 挂在各自菜单下")
    void parentRelationsShouldBeConsistent() {
        List<Map<String, Object>> menus = jdbcTemplate.queryForList(
            "select id, parent_id from lx_sys_resource where resource_type = 'MENU'");
        assertThat(menus).allSatisfy(menu -> {
            long expectedParent = ((Number) menu.get("id")).longValue() == 3601L ? 3600L : 1000L;
            assertThat(((Number) menu.get("parent_id")).longValue()).isEqualTo(expectedParent);
        });
        assertThat(jdbcTemplate.queryForList("""
            select id from lx_sys_resource
            where scope = 'P' and visible = false and ((id = 3600 and parent_id = 0) or (id = 3601 and parent_id = 3600))
            order by id
            """, Long.class)).containsExactly(3600L, 3601L);

        Long orphanChildren = jdbcTemplate.queryForObject(
            "select count(*) from lx_sys_resource r "
                + "where r.resource_type in ('BUTTON', 'API') "
                + "and not exists (select 1 from lx_sys_resource p where p.id = r.parent_id and p.resource_type = 'MENU')",
            Long.class);
        assertThat(orphanChildren).as("按钮与 API 必须挂在菜单下").isZero();
    }

    @Test
    @DisplayName("操作权限与 API 同源，字段能力必须属于受控字段注册表")
    void everyButtonPermissionShouldHaveApiRow() {
        Map<String, Long> fieldPermissions = new LinkedHashMap<>();
        register(fieldPermissions, 1200L, UserFields.DEFINITIONS);
        for (BusinessResources slice : BusinessDeclarations.catalog()) {
            register(fieldPermissions, slice.menuId(), slice.fields());
        }
        String placeholders = fieldPermissions.keySet().stream()
            .map(value -> "?")
            .collect(Collectors.joining(","));
        Long buttonsWithoutApi = jdbcTemplate.queryForObject(
            "select count(*) from lx_sys_resource b "
                + "where b.resource_type = 'BUTTON' and b.perms is not null "
                + "and b.perms not in (" + placeholders + ") "
                + "and not exists (select 1 from lx_sys_resource a "
                + "  where a.resource_type = 'API' and a.perms = b.perms)",
            Long.class, fieldPermissions.keySet().toArray());

        assertThat(buttonsWithoutApi)
            .as("未注册为字段能力的操作按钮必须有对应 API")
            .isZero();
        for (var entry : fieldPermissions.entrySet()) {
            Long matches = jdbcTemplate.queryForObject("""
                select count(*) from lx_sys_resource
                where perms = ? and resource_type = 'BUTTON' and scope = 'T' and parent_id = ?
                """, Long.class, entry.getKey(), entry.getValue());
            assertThat(matches).isEqualTo(1L);
        }
    }

    private void register(Map<String, Long> permissions, long parent, List<FieldDefinition> fields) {
        for (var field : fields) {
            for (var permission : List.of(field.rawPermission(), field.maskedPermission(), field.writePermission())) {
                assertThat(permissions.putIfAbsent(permission, parent)).isNull();
            }
        }
    }

    @Test
    void unregisteredFieldCapabilityCannotBypassApiConsistencyGate() {
        jdbcTemplate.update("insert into lx_sys_resource(id,parent_id,resource_type,scope,resource_code,resource_name,perms) "
            + "values(999991,1200,'BUTTON','T','it:unregistered-field','未注册字段能力','system:user:field:rogue:raw')");
        org.assertj.core.api.Assertions.assertThatThrownBy(this::everyButtonPermissionShouldHaveApiRow)
            .isInstanceOf(AssertionError.class);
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
        assertThat(scopeOf("system:organization:list")).isEqualTo("T");
        assertThat(scopeOf("system:department:list")).isEqualTo("T");
        assertThat(scopeOf("system:post:list")).isEqualTo("T");
        assertThat(scopeOf("system:user:assign-membership")).isEqualTo("T");
        assertThat(scopeOf("system:audit:list")).isEqualTo("T");
        assertThat(scopeOf("system:audit:export")).isEqualTo("T");
    }

    @Test
    @DisplayName("审计目录独立授权：仅平台管理员自动获得，重复执行不重复授权")
    void auditSeedShouldGrantOnlyPlatformAdminAndBeIdempotent() throws Exception {
        jdbcTemplate.update("insert into lx_sys_role(id,tenant_id,role_code,role_name) "
            + "values(90001,1,'ROLE_ADMIN','平台管理员') on conflict do nothing");
        long versionBefore = jdbcTemplate.queryForObject(
            "select session_version from lx_sys_tenant where id = 1", Long.class);

        runAuditSeed();
        runAuditSeed();

        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from lx_sys_role_resource where role_id = 90001 and resource_id in (3300,3301,1930,1931,1932)",
            Long.class)).isEqualTo(5L);
        assertThat(jdbcTemplate.queryForObject(
            "select session_version from lx_sys_tenant where id = 1", Long.class)).isEqualTo(versionBefore + 1);
    }

    @Test
    void replayingCoreSeedDoesNotGrantOtherBusinessMenusToExistingAdministrators() throws Exception {
        jdbcTemplate.update("""
            insert into lx_sys_role(id, tenant_id, role_code, role_name)
            values (90001, 1, 'ROLE_ADMIN', '平台管理员')
            """);
        jdbcTemplate.update("""
            insert into lx_sys_resource(id, parent_id, resource_type, scope, resource_code, resource_name, perms)
            values
              (87654321, 1000, 'MENU', 'T', 'retail:order:list', '订单', 'retail:order:list'),
              (1828, 1000, 'MENU', 'T', 'other:retail:list', '结算', 'other:retail:list')
            """);

        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/R__resource_seed.sql"));
        }

        assertThat(jdbcTemplate.queryForList(
            "select resource_id from lx_sys_role_resource where role_id = 90001", Long.class))
            .contains(1000L, 1200L)
            .doesNotContain(1828L, 87654321L);
    }

    @Test
    void registeredBusinessSeedsAreRepeatableAndNeverImplicitlyGranted() throws Exception {
        jdbcTemplate.update("""
            insert into lx_sys_role(id, tenant_id, role_code, role_name)
            values (80001, 1, 'ROLE_ADMIN', '平台管理员')
            """);
        long before = countAll();

        try (Connection connection = dataSource.getConnection()) {
            for (var slice : BusinessDeclarations.catalog()) {
                var seed = new ClassPathResource("db/migration/" + slice.resourceSeed());
                ScriptUtils.executeSqlScript(connection, seed);
                ScriptUtils.executeSqlScript(connection, seed);
            }
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/R__resource_seed.sql"));
        }

        assertThat(countAll()).isEqualTo(before);
        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from lx_sys_role_resource where role_id = 80001 and resource_id >= 100000", Long.class
        )).isZero();
    }

    @Test
    void saasActionsRequireSeparateGrantsAndOnlyPlatformCanProvision() throws Exception {
        assertThat(scopeOf("system:tenant:provision")).isEqualTo("P");
        for (String action : List.of("file:list", "file:upload", "file:download", "file:delete",
            "notification:list", "notification:read", "asset:import", "asset:export")) {
            assertThat(scopeOf("system:" + action)).isEqualTo("T");
        }
        jdbcTemplate.update("""
            insert into lx_sys_role(id, tenant_id, role_code, role_name)
            values (80001, 1, 'ROLE_ADMIN', '平台管理员')
            """);
        var saas = new ClassPathResource("db/migration/R__saas_resource_seed.sql");
        long before = countAll();

        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, saas);
            ScriptUtils.executeSqlScript(connection, saas);
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/R__resource_seed.sql"));
        }

        assertThat(countAll()).isEqualTo(before);
        assertThat(jdbcTemplate.queryForObject("""
            select count(*) from lx_sys_role_resource
            where role_id = 80001 and (resource_id between 3400 and 3699 or resource_id >= 100000)
            """, Long.class)).isZero();
    }

    private void runAuditSeed() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/R__audit_resource_seed.sql"));
        }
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
