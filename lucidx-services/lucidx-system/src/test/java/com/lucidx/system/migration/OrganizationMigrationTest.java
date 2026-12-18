package com.lucidx.system.migration;

import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
class OrganizationMigrationTest {
    private SimpleDriverDataSource dataSource;
    private JdbcTemplate jdbc;
    private Flyway flyway;

    @BeforeEach
    void setUp() {
        dataSource = new SimpleDriverDataSource(new org.postgresql.Driver(), LxPostgresContainer.jdbcUrl(),
            LxPostgresContainer.username(), LxPostgresContainer.password());
        jdbc = new JdbcTemplate(dataSource);
        flyway = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").cleanDisabled(false).load();
        flyway.clean();
        flyway.migrate();
    }

    @Test
    void migrationShouldNotInventOrganizationsOrMemberships() {
        assertThat(jdbc.queryForObject("select count(*) from lx_sys_organization", Long.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from lx_sys_user_department", Long.class)).isZero();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @Test
    void upgradeFromV2ShouldPreserveExistingUsers() {
        flyway.clean();
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
            .target(MigrationVersion.fromVersion("2")).load().migrate();
        jdbc.update("insert into lx_sys_tenant(id,tenant_code,tenant_name) values(9501,'legacy','存量企业')");
        jdbc.update("insert into lx_sys_user(id,tenant_id,username,password_hash) values(31,9501,'legacy-user','test-hash')");
        flyway.migrate();
        assertThat(jdbc.queryForObject("select username from lx_sys_user where id=31", String.class)).isEqualTo("legacy-user");
        assertThat(jdbc.queryForObject("select count(*) from lx_sys_user_department where user_id=31", Long.class)).isZero();
    }

    @Test
    void compositeForeignKeysShouldRejectCrossTenantRelations() {
        jdbc.update("insert into lx_sys_tenant(id,tenant_code,tenant_name) values(9501,'a','企业A'),(9502,'b','企业B')");
        jdbc.update("insert into lx_sys_user(id,tenant_id,username,password_hash) values(31,9501,'user-a','test-hash')");
        jdbc.update("insert into lx_sys_organization(id,tenant_id,organization_code,organization_name) values(11,9502,'HQ','总部B')");
        jdbc.update("insert into lx_sys_department(id,tenant_id,organization_id,department_code,department_name) values(21,9502,11,'RD','研发B')");
        assertThatThrownBy(() -> jdbc.update("insert into lx_sys_department(id,tenant_id,organization_id,department_code,department_name) values(22,9501,11,'BAD','错误部门')"))
            .hasMessageContaining("fk_lx_department_organization");
        assertThatThrownBy(() -> jdbc.update("insert into lx_sys_user_department(tenant_id,user_id,department_id,is_primary) values(9501,31,21,true)"))
            .hasMessageContaining("fk_lx_user_department_department");
    }

    @Test
    void oneUserCanOnlyHaveOnePrimaryDepartment() {
        jdbc.update("insert into lx_sys_tenant(id,tenant_code,tenant_name) values(9501,'a','企业A')");
        jdbc.update("insert into lx_sys_user(id,tenant_id,username,password_hash) values(31,9501,'user-a','test-hash')");
        jdbc.update("insert into lx_sys_organization(id,tenant_id,organization_code,organization_name) values(11,9501,'HQ','总部')");
        jdbc.update("insert into lx_sys_department(id,tenant_id,organization_id,department_code,department_name) values(21,9501,11,'RD','研发'),(22,9501,11,'QA','测试')");
        jdbc.update("insert into lx_sys_user_department(tenant_id,user_id,department_id,is_primary) values(9501,31,21,true)");
        assertThatThrownBy(() -> jdbc.update("insert into lx_sys_user_department(tenant_id,user_id,department_id,is_primary) values(9501,31,22,true)"))
            .hasMessageContaining("uk_lx_user_primary_department");
    }

    @Test
    void organizationResourcesShouldBeGrantedIdempotentlyOnlyToPlatformAdmin() throws Exception {
        jdbc.update("insert into lx_sys_role(id,tenant_id,role_code,role_name) values(90001,1,'ROLE_ADMIN','平台管理员')");
        long before = version();
        runSeed();
        assertThat(jdbc.queryForObject("select count(*) from lx_sys_role_resource where role_id=90001", Long.class)).isEqualTo(33L);
        assertThat(version()).isEqualTo(before + 1);
        runSeed();
        assertThat(version()).isEqualTo(before + 1);
        assertThat(jdbc.queryForObject("select count(*) from lx_sys_resource where id between 1900 and 1919", Long.class)).isEqualTo(20L);
    }

    private long version() {
        return jdbc.queryForObject("select session_version from lx_sys_tenant where id=1", Long.class);
    }

    private void runSeed() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/R__organization_resource_seed.sql"));
        }
    }
}
