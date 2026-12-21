package com.lucidx.common.redis.autoconfigure;

import java.time.Duration;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

/** 拓扑和账号仅使用 spring.data.redis，客户端补充参数在这里统一限界。 */
@Validated
@ConfigurationProperties("lucidx.redis.client")
public record LxRedisClientProperties(
	@DefaultValue("4") @Min(2) @Max(64) int ioThreads,
	@DefaultValue("4") @Min(2) @Max(64) int computationThreads,
	@DefaultValue("1024") @Min(1) @Max(65536) int queueCapacity,
	@DefaultValue("100ms") Duration reconnectMin,
	@DefaultValue("5s") Duration reconnectMax
) {
	public LxRedisClientProperties {
		Assert.isTrue(ioThreads >= 2 && ioThreads <= 64, "Redis IO threads must be 2..64");
		Assert.isTrue(computationThreads >= 2 && computationThreads <= 64, "Redis computation threads must be 2..64");
		Assert.isTrue(queueCapacity >= 1 && queueCapacity <= 65536, "Redis queue capacity must be 1..65536");
		checkTimeout(reconnectMin);
		checkTimeout(reconnectMax);
		Assert.isTrue(reconnectMin.compareTo(reconnectMax) <= 0, "Redis reconnect range is inverted");
	}

	static void validate(DataRedisProperties connection) {
		DataRedisProperties.Cluster cluster = connection.getCluster();
		DataRedisProperties.Sentinel sentinel = connection.getSentinel();
		Assert.isTrue(cluster == null || sentinel == null, "Select one Redis topology");
		if (cluster != null) {
			checkNodes(cluster.getNodes());
			Assert.isTrue(connection.getDatabase() == 0, "Redis Cluster requires database 0");
			Integer redirects = cluster.getMaxRedirects();
			Assert.isTrue(redirects == null || redirects >= 1 && redirects <= 16, "Redis redirects must be 1..16");
		}
		if (sentinel != null) {
			checkNodes(sentinel.getNodes());
			Assert.hasText(sentinel.getMaster(), "Redis Sentinel master is required");
		}
		Assert.isTrue(connection.getMasterreplica() == null, "Select Single, Sentinel or Cluster");
		Assert.isTrue(!StringUtils.hasText(connection.getUrl()), "Use Redis host and port or topology nodes");
		checkTimeout(connection.getConnectTimeout());
		checkTimeout(connection.getTimeout());

		DataRedisProperties.Pool pool = connection.getLettuce().getPool();
		Assert.isTrue(pool.getMaxActive() > 0 && pool.getMaxActive() <= 512, "Redis pool maximum must be 1..512");
		Assert.isTrue(pool.getMinIdle() >= 0 && pool.getMinIdle() <= pool.getMaxIdle()
			&& pool.getMaxIdle() <= pool.getMaxActive(), "Redis idle range exceeds pool size");
		checkTimeout(pool.getMaxWait());
	}

	private static void checkTimeout(Duration value) {
		Assert.isTrue(value != null && value.toMillis() > 0 && value.compareTo(Duration.ofMinutes(2)) <= 0,
			"Redis timeouts must be between 1ms and 2min");
	}

	private static void checkNodes(List<String> nodes) {
		Assert.notEmpty(nodes, "Redis nodes are required");
		for (String node : nodes) {
			Assert.isTrue(StringUtils.hasText(node) && !node.contains("://") && !node.contains("@"),
				"Redis nodes require host:port without credentials");
		}
	}
}
