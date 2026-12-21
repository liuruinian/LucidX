package com.lucidx.system.migration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.lucidx.test.support.container.LxPostgresContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 最终单基线迁移验收：V1 一次建齐 12 张表（无 del_flag、普通唯一索引）且重复执行幂等。
 *
 * <p>只跑在真实 PostgreSQL 上：唯一索引与 {@code timestamptz} 的行为在 H2 上不一致，
 * 用内存库验证等于自己骗自己。Docker 不可用时整类跳过。</p>
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("V1 最终单基线迁移")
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
    @DisplayName("空库执行成功，基础表与注册迁移均按顺序落库")
    void shouldMigrateEmptyDatabase() {
        flyway.clean();

        MigrateResult result = flyway.migrate();

        assertThat(result.migrationsExecuted).isGreaterThanOrEqualTo(1);
        assertThat(tableNames())
            .contains("lx_sys_tenant", "lx_sys_user", "lx_sys_resource", "lx_sys_role",
                "lx_sys_role_resource", "lx_sys_user_role", "lx_sys_tenant_resource",
                "lx_sys_product_package", "lx_sys_product_package_resource",
                "lx_sys_dict_type", "lx_sys_dict_item", "apisix_ak_custom_binds",
                "apisix_ak_custom_routes", "apisix_openapi_routes", "lx_sys_organization",
                "lx_sys_department", "lx_sys_post", "lx_sys_user_department", "lx_sys_user_post",
                "lx_sys_audit_outbox", "lx_sys_audit_receipt", "lx_sys_audit_event", "lx_sys_oidc_binding");

        var expected = new ArrayList<>(List.of("1", "2", "3", "4", "5", "6", "7", "8", "9"));
        BusinessDeclarations.catalog().stream()
            .map(extension -> extension.migrationVersion())
            .sorted()
            .map(String::valueOf)
            .forEach(expected::add);
        expected.addAll(List.of("11", "12", "13", "14", "15"));
        expected.sort(java.util.Comparator.comparingLong(Long::parseLong));

        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from flyway_schema_history where version is not null", Long.class
        )).isEqualTo((long) expected.size());
        assertThat(jdbcTemplate.queryForList(
            "select version from flyway_schema_history where version is not null order by installed_rank",
            String.class
        )).containsExactlyElementsOf(expected);
    }

    @Test
    @DisplayName("最终基线所有表都不包含 del_flag 列")
    void noTableShouldContainDelFlag() {
        flyway.clean();
        flyway.migrate();

        Long count = jdbcTemplate.queryForObject(
            "select count(*) from information_schema.columns "
                + "where table_schema = current_schema() and column_name = 'del_flag'",
            Long.class);
        assertThat(count).isZero();
    }

    @Test
    @DisplayName("编码等既有唯一索引为普通索引，主部门条件唯一另行验收")
    void uniqueIndexesShouldNotBePartial() {
        flyway.clean();
        flyway.migrate();

        List<String> indexDefs = jdbcTemplate.queryForList(
            "select indexdef from pg_indexes where schemaname = current_schema() "
                + "and indexname in ('uk_lx_tenant_code','uk_lx_user','uk_lx_resource_code','uk_lx_role',"
                + "'uk_lx_package_code','uk_lx_package_name',"
                + "'uk_lx_dict_type_code','uk_lx_dict_item_type_value','uk_apisix_app_key',"
                + "'uk_apisix_customer_tenant','uk_openapi_route_key','uk_lx_user_tenant_id',"
                + "'uk_lx_organization_code','uk_lx_department_code','uk_lx_post_code')",
            String.class);
        assertThat(indexDefs).hasSize(15).allSatisfy(indexDef -> assertThat(indexDef).doesNotContain("WHERE"));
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
    @DisplayName("租户编码唯一：删除前冲突被拒；物理删除后可复用编码")
    void tenantCodeShouldBeUniqueUntilPhysicalDelete() {
        flyway.clean();
        flyway.migrate();

        insertTenant(101L, "T001");
        assertThatThrownBy(() -> insertTenant(102L, "T001"))
            .as("租户编码重复必须被唯一索引拒绝")
            .hasMessageContaining("uk_lx_tenant_code");

        // 物理删除后编码可以被新租户复用
        jdbcTemplate.update("delete from lx_sys_tenant where id = 101");
        insertTenant(103L, "T001");

        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from lx_sys_tenant where tenant_code = 'T001'", Long.class)).isEqualTo(1L);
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

        insertTenant(101L, "T001");
        jdbcTemplate.update(
            "update lx_sys_tenant set created_at = timestamptz '2026-12-14 08:30:00+08' where id = 101");

        String rendered = jdbcTemplate.queryForObject(
            "select to_char(created_at at time zone 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI') "
                + "from lx_sys_tenant where id = 101", String.class);

        assertThat(rendered).isEqualTo("2026-12-14 08:30");
    }

	@Test
	void upgradesExistingBindingsWithoutSchedulingCredentialReplacement() {
		this.flyway.clean();
		Flyway previous = Flyway.configure()
			.dataSource(Objects.requireNonNull(this.jdbcTemplate.getDataSource()))
			.locations("classpath:db/migration")
			.target("14")
			.load();
		previous.migrate();
		insertTenant(603L, "prior-delivery");
		this.jdbcTemplate.update("""
			insert into apisix_ak_custom_binds
				(id, tenant_id, customer_code, customer_name, app_key, secret_key, sync_status)
			values (604, 603, 'cust', 'customer', 'prior', concat('AK:', 604), 'SYNCED')
			""");

		this.flyway.migrate();
		this.flyway.validate();

		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from apisix_ak_custom_binds
			where id = 604 and tenant_id = 603 and sync_action = 'LABELS' and not sync_dirty
			  and sync_owner is null and sync_until is null and sync_status = 'SYNCED'
			  and secret_key = concat('AK:', 604)
			""", Long.class)).isOne();
	}

    @Test
    void upgradesVersionSixWithoutLosingRowsOrSharingTenantData() {
        flyway.clean();
        var previous = Flyway.configure()
            .dataSource(Objects.requireNonNull(jdbcTemplate.getDataSource()))
            .locations("classpath:db/migration")
            .target("6")
            .load();
        previous.migrate();
        insertTenant(601L, "before-saas");
        insertUser(602L, 601L, "retained");

        flyway.migrate();
        flyway.validate();

        assertThat(jdbcTemplate.queryForObject(
            "select username from lx_sys_user where tenant_id = 601 and id = 602", String.class
        )).isEqualTo("retained");
        assertThat(jdbcTemplate.queryForList("""
            select script from flyway_schema_history where version in ('7','8','9','10') order by installed_rank
            """, String.class))
            .containsExactly("V7__tenant_provisioning.sql", "V8__file_object.sql", "V9__notification.sql", "V10__demo_asset.sql");
        assertThat(jdbcTemplate.queryForList("""
            select script from flyway_schema_history where version in ('11','12','13','14','15')
            order by installed_rank
            """, String.class)).containsExactly(
                "V11__policy_revision.sql",
                "V12__audit_delivery.sql",
                "V13__audit_monthly_maintenance.sql",
                "V14__api_key_reconciliation.sql",
                "V15__api_key_delivery.sql"
            );

        for (String table : List.of("lx_tenant_provisioning", "lx_file_object", "lx_file_cleanup", "lx_notify_outbox",
            "lx_notify_receipt", "lx_notify_inbox", "lx_demo_asset")) {
            assertThat(jdbcTemplate.queryForList("""
                select column_name from information_schema.columns where table_schema = current_schema() and table_name = ?
                """, String.class, table))
                .as(table)
                .contains("tenant_id", "owner_user_id", "owner_dept_id", "owner_org_id", "created_by", "created_at",
                    "updated_by", "updated_at");
            assertThat(jdbcTemplate.queryForList("""
                select column_name from information_schema.columns
                where table_schema = current_schema() and table_name = ? and is_nullable = 'NO'
                """, String.class, table))
                .contains("tenant_id", "owner_user_id");
        }
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    private List<String> tableNames() {
        return jdbcTemplate.queryForList(
            "select table_name from information_schema.tables where table_schema = current_schema()",
            String.class);
    }

    private void insertTenant(long id, String code) {
        jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name) values (?, ?, ?)",
            id, code, "租户" + id);
    }

    private void insertUser(long id, long tenantId, String username) {
        jdbcTemplate.update(
            "insert into lx_sys_user (id, tenant_id, username, password_hash) values (?, ?, ?, ?)",
            id, tenantId, username, "$2a$10$abcdefghijklmnopqrstuv");
    }
}
