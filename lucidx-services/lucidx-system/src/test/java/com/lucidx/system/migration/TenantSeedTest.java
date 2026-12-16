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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 租户种子验收：平台租户固定主键落库、字段正确、重复执行无副作用。
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("租户种子")
class TenantSeedTest {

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
    @DisplayName("平台租户：id=1、platform、PLATFORM、ROW、ACTIVE、session_version=0")
    void shouldSeedPlatformTenant() {
        Map<String, Object> tenant = jdbcTemplate.queryForMap(
                "select id, tenant_code, tenant_name, tenant_type, isolation_mode, status, session_version "
                        + "from lx_sys_tenant where id = 1");

        assertThat(((Number) tenant.get("id")).longValue()).isEqualTo(1L);
        assertThat(tenant.get("tenant_code")).isEqualTo("platform");
        assertThat(tenant.get("tenant_name")).isEqualTo("平台租户");
        assertThat(tenant.get("tenant_type")).isEqualTo("PLATFORM");
        assertThat(tenant.get("isolation_mode")).isEqualTo("ROW");
        assertThat(tenant.get("status")).isEqualTo("ACTIVE");
        assertThat(((Number) tenant.get("session_version")).longValue()).isZero();
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_tenant", Long.class))
                .isEqualTo(1L);
    }

    @Test
    @DisplayName("种子可重复执行：再跑一遍行数与内容不变")
    void seedShouldBeIdempotent() throws Exception {
        long before = jdbcTemplate.queryForObject("select count(*) from lx_sys_tenant", Long.class);

        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/R__tenant_seed.sql"));
        }

        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_tenant", Long.class))
                .isEqualTo(before);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_tenant where id = 1 and tenant_code = 'platform'", Long.class))
                .isEqualTo(1L);
    }
}
