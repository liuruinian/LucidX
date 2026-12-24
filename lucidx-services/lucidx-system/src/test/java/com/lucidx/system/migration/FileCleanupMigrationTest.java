package com.lucidx.system.migration;

import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Testcontainers;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class FileCleanupMigrationTest {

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
	}

	@Test
	void addsCleanupKindAndClaimLeaseColumns() {
		this.flyway.migrate();

		assertThat(this.jdbc.queryForList("""
			select column_name from information_schema.columns
			where table_schema = current_schema() and table_name = 'lx_file_cleanup'
			and column_name in ('kind', 'lease_until', 'claim_token')
			""", String.class))
			.containsExactlyInAnyOrder("kind", "lease_until", "claim_token");
		assertThat(this.jdbc.queryForObject("""
			select column_default from information_schema.columns
			where table_schema = current_schema() and table_name = 'lx_file_cleanup' and column_name = 'kind'
			""", String.class)).isEqualTo("'DELETE'::character varying");
	}
}
