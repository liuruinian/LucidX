package com.lucidx.system.migration;

import java.util.UUID;

import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
class UserSessionResourceMigrationTest {

	private JdbcTemplate jdbc;

	private Flyway flyway;

	@BeforeEach
	void setUp() {
		SimpleDriverDataSource dataSource = new SimpleDriverDataSource(new org.postgresql.Driver(),
				LxPostgresContainer.jdbcUrl(), LxPostgresContainer.username(), LxPostgresContainer.password());
		this.jdbc = new JdbcTemplate(dataSource);
		this.flyway = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
				.cleanDisabled(false).load();
		this.flyway.clean();
		this.flyway.migrate();
	}

	@Test
	void addsSessionAndRevisionColumnsWithZeroDefaults() {
		assertThat(this.jdbc.queryForObject(
				"select column_default from information_schema.columns where table_schema=current_schema() "
						+ "and table_name='lx_sys_user' and column_name='user_session_version'",
				String.class)).isEqualTo("0");
		assertThat(this.jdbc.queryForObject(
				"select column_default from information_schema.columns where table_schema=current_schema() "
						+ "and table_name='lx_sys_resource' and column_name='revision'",
				String.class)).isEqualTo("0");
	}

	@Test
	void userChangesRefreshOnlyTheirTenantPolicyRevision() {
		this.jdbc.update("insert into lx_sys_tenant(id,tenant_code,tenant_name) values(9101,'a','A'),(9102,'b','B')");
		this.jdbc.update("insert into lx_sys_user(id,tenant_id,username,password_hash) "
				+ "values(9111,9101,'alice','hash'),(9112,9102,'bob','hash')");
		UUID beforeA = this.jdbc.queryForObject("select policy_revision from lx_sys_tenant where id=9101", UUID.class);
		UUID beforeB = this.jdbc.queryForObject("select policy_revision from lx_sys_tenant where id=9102", UUID.class);

		this.jdbc.update("update lx_sys_user set nickname='Alice' where id=9111");

		assertThat(this.jdbc.queryForObject("select policy_revision from lx_sys_tenant where id=9101", UUID.class))
				.isNotEqualTo(beforeA);
		assertThat(this.jdbc.queryForObject("select policy_revision from lx_sys_tenant where id=9102", UUID.class))
				.isEqualTo(beforeB);
		assertThat(this.jdbc.queryForObject("select session_version from lx_sys_tenant where id=9101", Long.class))
				.isZero();
	}

	@Test
	void activeVisibleMenuRoutesAreUniqueAfterNormalization() {
		insertMenu(9201, "/test/menu-route", true, "ACTIVE");
		assertThatThrownBy(() -> insertMenu(9202, "/TEST/MENU-ROUTE/", true, "ACTIVE"))
				.hasMessageContaining("uk_lx_resource_active_menu_route");

		insertMenu(9203, "/TEST/MENU-ROUTE/", false, "ACTIVE");
		insertMenu(9204, "/test/menu-route", true, "DISABLED");
	}

	private void insertMenu(long id, String route, boolean visible, String status) {
		this.jdbc.update("insert into lx_sys_resource"
				+ "(id,resource_type,scope,resource_code,resource_name,route_path,component,visible,status) "
				+ "values(?,'MENU','T',?,'菜单',?,'system/user/index',?,?)",
				id, "menu:" + id, route, visible, status);
	}
}
