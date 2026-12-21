package com.lucidx.common.orm.autoconfigure;

import com.lucidx.test.support.container.LxPostgresContainer;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectionBudgetIntegrationTest {
	@Test
	void usesRealServerReservationsAndRejectsDeploymentsThatWouldExhaustPostgres() {
		ApplicationContextRunner context = new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
				ConnectionBudgetAutoConfiguration.class))
			.withPropertyValues(
				"spring.datasource.url=" + LxPostgresContainer.jdbcUrl(),
				"spring.datasource.username=" + LxPostgresContainer.username(),
				"spring.datasource.password=" + LxPostgresContainer.password(),
				"spring.datasource.hikari.maximum-pool-size=3",
				"lucidx.orm.budget.max-replicas=4",
				"lucidx.orm.budget.extra-replicas=2",
				"lucidx.orm.budget.other-connections=11"
			);

		context.run(result -> {
			assertThat(result).hasNotFailed();
			JdbcTemplate database = new JdbcTemplate(result.getBean(HikariDataSource.class));
			int capacity = database.queryForObject("""
				select current_setting('max_connections')::int
						- current_setting('reserved_connections')::int
						- current_setting('superuser_reserved_connections')::int
				""", Integer.class);
			ConnectionBudget budget = result.getBean(ConnectionBudget.class);

			assertThat(budget.required()).isEqualTo(18);
			assertThat(budget.available()).isEqualTo(capacity - 11);
			assertThat(budget.replicaLimit()).isEqualTo((capacity - 11) / 3 - 2);
		});

		context.withPropertyValues("lucidx.orm.budget.max-replicas=100000")
			.run(result -> {
				assertThat(result).hasFailed();
				assertThat(result.getStartupFailure()).hasRootCauseInstanceOf(IllegalStateException.class);
				assertThat(result.getStartupFailure()).hasStackTraceContaining("PostgreSQL");
			});
	}
}
