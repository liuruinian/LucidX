package com.lucidx.extension;

import java.util.List;

import com.lucidx.common.permission.BusinessResources;
import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExtensionMigrationTest {
	@Test
	void extensionHasItsOwnHistoryAndRequiresTheInstalledCore() {
		PostgreSQLContainer<? extends PostgreSQLContainer<?>> pg = LxPostgresContainer.get();
		DriverManagerDataSource db = new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
		Flyway core = Flyway.configure()
			.dataSource(db)
			.load();
		ExtensionRegistration registration = new ExtensionRegistration("sample", 11, 150001, List.of());
		JdbcTemplate jdbc = new JdbcTemplate(db);

		assertThatThrownBy(() -> registration.install(core)).isInstanceOf(IllegalStateException.class);
		core.migrate();
		int original = core.info().applied().length;

		registration.install(core);
		registration.install(core);

		core.validate();
		assertThat(core.info().applied()).hasSize(original);
		assertThat(jdbc.queryForObject("select count(*) from lx_sample_fixture", Integer.class)).isEqualTo(1);
		assertThat(BusinessResources.register(List.of(), List.of(registration))).isEmpty();
		assertThat(new ExtensionRegistration("missing", 17, 150002, List.of()).prefix()).isEqualTo("system:missing");
		assertThatThrownBy(() -> new ExtensionRegistration("missing", 17, 150002, List.of()).install(core))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new ExtensionRegistration("../../outside", 11, 150001, List.of()))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
