package com.lucidx.system.migration;

import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V1 基线迁移验收：空库执行成功、重复执行幂等、部分唯一索引行为符合设计。
 *
 * <p>只跑在真实 PostgreSQL 上：部分索引（{@code WHERE del_flag='0'}）与 {@code timestamptz}
 * 的行为在 H2 上不一致，用内存库验证等于自己骗自己。Docker 不可用时整类跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("V1 基线迁移")
class BaselineMigrationTest {

    private JdbcTemplate jdbcTemplate;
    private Flyway flyway;

    @BeforeEach
    void setUp() {
        SimpleDriverDataSource dataSource = new SimpleDriverDataSource(
                new org.postgresql.Driver(),
                LxPostgresContainer.jdbcUrl(),
                LxPostgresContainer.username(),
                LxPostgresContainer.password());
        jdbcTemplate = new JdbcTemplate(dataSource);
        flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load();
    }

    @Test
    @DisplayName("空库执行成功，七张表齐全")
    void shouldMigrateEmptyDatabase() {
        flyway.clean();

        MigrateResult result = flyway.migrate();

        // V1 基线 + R__ 资源种子（可重复脚本），数量随后续迁移增加而变化
        assertThat(result.migrationsExecuted).isGreaterThanOrEqualTo(1);
        assertThat(tableNames())
                .contains("lx_sys_tenant", "lx_sys_user", "lx_sys_resource", "lx_sys_role",
                        "lx_sys_role_resource", "lx_sys_user_role", "lx_sys_tenant_resource",
                        "lx_sys_dict_type", "lx_sys_dict_item", "apisix_ak_custom_binds",
                        "apisix_ak_custom_routes", "apisix_openapi_routes");
    }

    @Test
    @DisplayName("重复执行幂等：第二次迁移不再执行任何脚本")
    void shouldBeIdempotentOnSecondMigrate() {
        flyway.clean();
        flyway.migrate();

        MigrateResult second = flyway.migrate();

        assertThat(second.migrationsExecuted).isZero();
    }

    @Test
    @DisplayName("租户编码唯一：有效记录冲突被拒；软删后可复用编码")
    void tenantCodeShouldBeUniqueOnlyForActiveRows() {
        flyway.clean();
        flyway.migrate();

        insertTenant(1L, "T001", "0");
        assertThatThrownBy(() -> insertTenant(2L, "T001", "0"))
                .as("有效租户编码重复必须被唯一索引拒绝")
                .hasMessageContaining("uk_lx_tenant_code");

        // 软删后编码可以被新租户复用——这正是部分唯一索引存在的理由
        jdbcTemplate.update("update lx_sys_tenant set del_flag = '1' where id = 1");
        insertTenant(3L, "T001", "0");

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_tenant where tenant_code = 'T001'", Long.class)).isEqualTo(2L);
    }

    @Test
    @DisplayName("用户名同租户唯一、跨租户可同名")
    void usernameShouldBeUniqueWithinTenantOnly() {
        flyway.clean();
        flyway.migrate();

        insertUser(11L, 100L, "alice");
        assertThatThrownBy(() -> insertUser(12L, 100L, "alice"))
                .as("同租户同名用户必须被拒绝")
                .hasMessageContaining("uk_lx_user");

        insertUser(13L, 200L, "alice");

        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_user where username = 'alice'", Long.class)).isEqualTo(2L);
    }

    @Test
    @DisplayName("时间字段是 timestamptz，默认值与时区偏移可正确往返")
    void auditTimestampsShouldKeepOffset() {
        flyway.clean();
        flyway.migrate();

        insertTenant(1L, "T001", "0");
        jdbcTemplate.update(
                "update lx_sys_tenant set created_at = timestamptz '2026-12-14 08:30:00+08' where id = 1");

        String rendered = jdbcTemplate.queryForObject(
                "select to_char(created_at at time zone 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI') "
                        + "from lx_sys_tenant where id = 1", String.class);

        assertThat(rendered).isEqualTo("2026-12-14 08:30");
    }

    private List<String> tableNames() {
        return jdbcTemplate.queryForList(
                "select table_name from information_schema.tables where table_schema = current_schema()",
                String.class);
    }

    private void insertTenant(long id, String code, String delFlag) {
        jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name, del_flag) values (?, ?, ?, ?)",
                id, code, "租户" + id, delFlag);
    }

    private void insertUser(long id, long tenantId, String username) {
        jdbcTemplate.update(
                "insert into lx_sys_user (id, tenant_id, username, password_hash) values (?, ?, ?, ?)",
                id, tenantId, username, "$2a$10$abcdefghijklmnopqrstuv");
    }
}
