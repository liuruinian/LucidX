package com.lucidx.test.support.tenant;

import com.lucidx.test.support.container.LxPostgresContainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 用真实 PostgreSQL 验证自检本身能拦住两类配置错误。
 *
 * <p>默认不跑（需要 Docker）：{@code mvn test -Dlucidx.testcontainers=true}。</p>
 */
@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
@DisplayName("租户表与 ignore-tables 自检")
class TenantTableConsistencyTest {

    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void prepareSchema() {
        org.postgresql.Driver driver = new org.postgresql.Driver();
        String baseUrl = LxPostgresContainer.jdbcUrl();

        // 自检拿的是 current_schema()：用独立 schema 隔离，避免同 JVM 其他容器用例建的表混进来
        JdbcTemplate bootstrap = new JdbcTemplate(new SimpleDriverDataSource(driver, baseUrl,
                LxPostgresContainer.username(), LxPostgresContainer.password()));
        bootstrap.execute("create schema if not exists lx_consistency");

        String scopedUrl = baseUrl + (baseUrl.contains("?") ? "&" : "?") + "currentSchema=lx_consistency";
        jdbcTemplate = new JdbcTemplate(new SimpleDriverDataSource(driver, scopedUrl,
                LxPostgresContainer.username(), LxPostgresContainer.password()));

        jdbcTemplate.execute("drop table if exists t_lx_tenant_table");
        jdbcTemplate.execute("drop table if exists t_lx_global_dict");
        jdbcTemplate.execute("create table t_lx_tenant_table(id bigint primary key, tenant_id bigint not null)");
        jdbcTemplate.execute("create table t_lx_global_dict(id bigint primary key, dict_key varchar(64))");
    }

    @Test
    @DisplayName("无租户表未进白名单 → 报错；补齐白名单后通过")
    void missingIgnoreEntryShouldBeDetected() {
        assertThatThrownBy(() -> TenantTableConsistency.assertConsistent(
                jdbcTemplate, List.of(), List.of()))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("t_lx_global_dict");

        assertThatCode(() -> TenantTableConsistency.assertConsistent(
                jdbcTemplate, List.of("t_lx_global_dict"), List.of()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("含 tenant_id 的表被误加进白名单 → 报错（否则隔离直接失效）")
    void tenantTableInIgnoreListShouldBeDetected() {
        List<String> problems = TenantTableConsistency.problems(
                jdbcTemplate, List.of("t_lx_global_dict", "T_LX_TENANT_TABLE"), List.of());

        assertThat(problems)
                .hasSize(1)
                .first()
                .asString()
                .contains("t_lx_tenant_table")
                .contains("隔离将失效");
    }

    @Test
    @DisplayName("extraTenantless 可用于放行对接方只读表")
    void extraTenantlessShouldAllowExplicitExceptions() {
        assertThatCode(() -> TenantTableConsistency.assertConsistent(
                jdbcTemplate, List.of(), List.of("t_lx_global_dict")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("库名/引号/大小写差异不影响比对")
    void namesShouldBeNormalized() {
        assertThatCode(() -> TenantTableConsistency.assertConsistent(
                jdbcTemplate, List.of("public.\"T_LX_GLOBAL_DICT\""), List.of()))
                .doesNotThrowAnyException();
    }
}
