package com.lucidx.ai.infrastructure;

import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
class AiMigrationIntegrationTest {

	@Test
	void migrateWhenFreshDatabaseCreatesTenantScopedAiTables() {
		org.testcontainers.containers.PostgreSQLContainer<?> container = LxPostgresContainer.get();
		String schema = "ai_migration_test";
		PGSimpleDataSource dataSource = new PGSimpleDataSource();
		dataSource.setURL(container.getJdbcUrl());
		dataSource.setUser(container.getUsername());
		dataSource.setPassword(container.getPassword());
		new JdbcTemplate(dataSource).execute("CREATE SCHEMA IF NOT EXISTS " + schema);
		Flyway flyway = Flyway.configure()
			.dataSource(dataSource)
			.schemas(schema)
			.defaultSchema(schema)
			.locations("classpath:db/extensions/ai")
			.table("flyway_history_ai")
			.load();
		flyway.migrate();

		assertThat(flyway.info().applied()).hasSize(5);
		assertThat(new JdbcTemplate(dataSource)
			.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
				+ "WHERE table_schema = '" + schema + "' AND table_name = 'lx_ai_supplier' "
				+ "AND column_name = 'tenant_id'", Integer.class))
			.isEqualTo(1);
	}
}
