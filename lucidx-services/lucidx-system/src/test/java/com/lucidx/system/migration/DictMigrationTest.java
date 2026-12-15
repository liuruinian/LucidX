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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 字典迁移与种子验收。
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("字典迁移与种子")
class DictMigrationTest {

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
        flyway.clean();
        flyway.migrate();
    }

    @Test
    @DisplayName("两张字典表与内置种子齐全")
    void shouldCreateTablesAndSeedBuiltins() {
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from information_schema.tables where table_schema = current_schema() "
                        + "and table_name in ('lx_sys_dict_type','lx_sys_dict_item')", Long.class))
                .isEqualTo(2L);
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_dict_type", Long.class))
                .isEqualTo(2L);
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_dict_item", Long.class))
                .isEqualTo(4L);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_sys_dict_type where system_flag = true", Long.class))
                .isEqualTo(2L);
    }

    @Test
    @DisplayName("类型编码与同类型值唯一，软删后可复用")
    void uniqueConstraintsShouldAllowReuseAfterSoftDelete() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                "insert into lx_sys_dict_type(id,type_code,type_name) values (1,'tenant_status','重复')"))
                .hasMessageContaining("uk_lx_dict_type_code");

        jdbcTemplate.update("update lx_sys_dict_type set del_flag = '1' where type_code = 'tenant_status'");
        jdbcTemplate.update("insert into lx_sys_dict_type(id,type_code,type_name) values (2,'tenant_status','新租户状态')");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "insert into lx_sys_dict_item(id,type_code,label,value) values (3,'data_scope','全部','ALL')"))
                .hasMessageContaining("uk_lx_dict_item_type_value");

        jdbcTemplate.update("update lx_sys_dict_item set del_flag = '1' where type_code = 'data_scope' and value = 'ALL'");
        jdbcTemplate.update("insert into lx_sys_dict_item(id,type_code,label,value) values (4,'data_scope','全部','ALL')");
    }

    @Test
    @DisplayName("种子重复执行幂等")
    void seedShouldBeIdempotent() throws Exception {
        long types = jdbcTemplate.queryForObject("select count(*) from lx_sys_dict_type", Long.class);
        long items = jdbcTemplate.queryForObject("select count(*) from lx_sys_dict_item", Long.class);

        try (Connection connection = jdbcTemplate.getDataSource().getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/R__dict_seed.sql"));
        }

        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_dict_type", Long.class)).isEqualTo(types);
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_dict_item", Long.class)).isEqualTo(items);
    }
}
