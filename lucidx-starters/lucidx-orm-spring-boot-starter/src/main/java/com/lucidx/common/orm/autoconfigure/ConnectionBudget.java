package com.lucidx.common.orm.autoconfigure;

import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** 启动时按每个副本的池上限计算最坏占用，额外副本涵盖发布与未退出的旧实例。 */
public record ConnectionBudget(
	int available,
	long required,
	int replicaLimit
) {
	static ConnectionBudget plan(int capacity, int pool, Settings settings) {
		if (pool <= 0 || capacity < 0) {
			throw new IllegalArgumentException("PostgreSQL 连接数或连接池大小无效");
		}

		int available = capacity - settings.otherConnections();
		long instances = (long) settings.maxReplicas() + settings.extraReplicas();
		long required = instances * pool;
		if (required > available) {
			throw new IllegalStateException("PostgreSQL 连接预算不足，最多可用 " + available + "，预计需要 " + required);
		}

		int limit = available / pool - settings.extraReplicas();
		return new ConnectionBudget(available, required, limit);
	}

	@Validated
	@ConfigurationProperties("lucidx.orm.budget")
	public record Settings(
		@DefaultValue("1") @Min(1) int maxReplicas,
		@DefaultValue("1") @Min(0) int extraReplicas,
		@DefaultValue("10") @Min(0) int otherConnections
	) {
		public Settings {
			if (maxReplicas <= 0 || extraReplicas < 0 || otherConnections < 0) {
				throw new IllegalArgumentException("最大副本数须为正数，发布副本和其他连接预留不得为负");
			}
		}
	}
}
