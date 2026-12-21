package com.lucidx.common.orm.autoconfigure;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectionBudgetTest {
	private final ApplicationContextRunner context = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(ConnectionBudgetAutoConfiguration.class));

	@Test
	void reservesOtherClientsAndRollingOverlapBeforeCalculatingTheReplicaLimit() {
		ConnectionBudget.Settings configuration = new ConnectionBudget.Settings(6, 2, 13);

		ConnectionBudget budget = ConnectionBudget.plan(93, 10, configuration);

		assertThat(budget.available()).isEqualTo(80);
		assertThat(budget.required()).isEqualTo(80);
		assertThat(budget.replicaLimit()).isEqualTo(6);
		assertThatThrownBy(() -> ConnectionBudget.plan(92, 10, configuration))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("79")
			.hasMessageContaining("80");
	}

	@Test
	void invalidOrOverflowingLimitsCannotApproveAnOversizedDeployment() {
		assertThatThrownBy(() -> new ConnectionBudget.Settings(0, 1, 10)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ConnectionBudget.Settings(1, -1, 10)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ConnectionBudget.Settings(1, 1, -1)).isInstanceOf(IllegalArgumentException.class);

		ConnectionBudget.Settings enormous = new ConnectionBudget.Settings(Integer.MAX_VALUE, Integer.MAX_VALUE, 0);
		assertThatThrownBy(() -> ConnectionBudget.plan(100, Integer.MAX_VALUE, enormous))
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> ConnectionBudget.plan(100, 0, enormous)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void hostWithoutHikariOrPostgresqlHasNoBudget() {
		this.context.run(result -> assertThat(result).doesNotHaveBean(ConnectionBudget.class));
		this.context.withBean(HikariDataSource.class, HikariDataSource::new)
			.withClassLoader(new FilteredClassLoader("org.postgresql"))
			.run(result -> assertThat(result).doesNotHaveBean(ConnectionBudget.class));
	}

	@Test
	void disabledOrmDoesNotOpenConnections() {
		this.context.withBean(HikariDataSource.class, HikariDataSource::new)
			.withPropertyValues("lucidx.orm.enabled=false")
			.run(result -> assertThat(result).doesNotHaveBean(ConnectionBudget.class));
	}

	@Test
	void customBudgetUsesTheSameBoundariesAndPreventsDefaultProbing() {
		ConnectionBudget custom = ConnectionBudget.plan(100, 10, new ConnectionBudget.Settings(4, 1, 15));
		this.context.withBean(HikariDataSource.class, HikariDataSource::new)
			.withBean(ConnectionBudget.class, () -> custom)
			.run(result -> assertThat(result.getBean(ConnectionBudget.class)).isSameAs(custom));
	}
}
