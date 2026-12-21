package com.lucidx.common.orm.autoconfigure;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

@AutoConfiguration(after = DataSourceAutoConfiguration.class)
@ConditionalOnClass(value = HikariDataSource.class, name = "org.postgresql.Driver")
@ConditionalOnSingleCandidate(HikariDataSource.class)
@ConditionalOnProperty(prefix = "lucidx.orm", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(ConnectionBudget.Settings.class)
public class ConnectionBudgetAutoConfiguration {
	private static final Logger log = LoggerFactory.getLogger(ConnectionBudgetAutoConfiguration.class);

	// 使用当前库和登录角色的较低上限。即使测试库账号是超级用户，也不能挪用保留连接。
	private static final String CAPACITY = """
		select least(
			current_setting('max_connections')::int
				- current_setting('superuser_reserved_connections')::int
				- current_setting('reserved_connections')::int,
			nullif(d.datconnlimit, -1),
			nullif(r.rolconnlimit, -1)
		)
		from pg_catalog.pg_database d
		cross join pg_catalog.pg_roles r
		where d.datname = current_database() and r.rolname = session_user
		""";

	@Bean
	@ConditionalOnMissingBean
	ConnectionBudget connectionBudget(HikariDataSource pool, ConnectionBudget.Settings settings) {
		Integer capacity = new JdbcTemplate(pool).queryForObject(CAPACITY, Integer.class);
		if (capacity == null) {
			throw new IllegalStateException("无法读取 PostgreSQL 连接上限");
		}
		ConnectionBudget budget = ConnectionBudget.plan(capacity, pool.getMaximumPoolSize(), settings);
		log.info("PostgreSQL 连接预算，已规划 {}，可用 {}，最大副本上限 {}",
			budget.required(), budget.available(), budget.replicaLimit());
		return budget;
	}
}
