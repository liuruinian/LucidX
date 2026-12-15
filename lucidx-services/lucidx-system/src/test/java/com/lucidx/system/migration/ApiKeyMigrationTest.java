package com.lucidx.system.migration;

import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("V4 API-Key 迁移")
@Testcontainers(disabledWithoutDocker = true)
class ApiKeyMigrationTest {

    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        SimpleDriverDataSource dataSource = new SimpleDriverDataSource(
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
    @DisplayName("三张表与核心约束存在")
    void tablesShouldExist() {
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from information_schema.tables where table_schema = current_schema() "
                        + "and table_name in ('apisix_ak_custom_binds','apisix_ak_custom_routes','apisix_openapi_routes')",
                Long.class)).isEqualTo(3L);
    }

    @Test
    @DisplayName("AppKey 全局唯一且删除后不复用；客户编码同租户软删后可复用")
    void appKeyShouldNeverBeReusedButCustomerCodeCan() {
        insertBind(1L, 100L, "C001", "ak_reuse");
        jdbcTemplate.update("update apisix_ak_custom_binds set del_flag = '1', status = 0 where id = 1");

        assertThatThrownBy(() -> insertBind(2L, 200L, "C002", "ak_reuse"))
                .hasMessageContaining("uk_apisix_app_key");

        insertBind(3L, 100L, "C001", "ak_other");
    }

    @Test
    @DisplayName("OpenAPI route_key 仅未删除记录唯一；JSONB 上游可落库")
    void routeKeyShouldBeUniqueOnlyForActiveRows() {
        jdbcTemplate.update("insert into apisix_openapi_routes(id, route_key, route_name, http_method, uri, "
                        + "upstream_nodes, hosts) values (10, 'user_page', '用户分页', 'GET', '/user/page', "
                        + "'[{\"host\":\"demo-app\",\"port\":5678,\"weight\":1}]'::jsonb, '[\"api.local\"]'::jsonb)");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "insert into apisix_openapi_routes(id, route_key, route_name, http_method, uri, upstream_nodes) "
                        + "values (11, 'user_page', '重复', 'GET', '/x', '[]'::jsonb)"))
                .hasMessageContaining("uk_openapi_route_key");

        jdbcTemplate.update("update apisix_openapi_routes set del_flag = '1' where id = 10");
        jdbcTemplate.update("insert into apisix_openapi_routes(id, route_key, route_name, http_method, uri, upstream_nodes) "
                + "values (12, 'user_page', '新路由', 'GET', '/x', '[]'::jsonb)");
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from apisix_openapi_routes where route_key = 'user_page'", Long.class)).isEqualTo(2L);
    }

    private void insertBind(long id, long tenantId, String customerCode, String appKey) {
        jdbcTemplate.update("insert into apisix_ak_custom_binds"
                        + "(id, tenant_id, customer_code, customer_name, app_key, secret_key) "
                        + "values (?, ?, ?, ?, ?, ?)",
                id, tenantId, customerCode, "客户" + id, appKey, "AK:v1:test");
    }
}
