package com.lucidx.common.redis.autoconfigure;

import java.time.Duration;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.api.StatefulConnection;
import io.lettuce.core.cluster.ClusterClientOptions;
import io.lettuce.core.resource.ClientResources;
import org.apache.commons.pool2.impl.GenericObjectPoolConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.redisson.config.ClusterServersConfig;
import org.redisson.config.SentinelServersConfig;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisSentinelConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettucePoolingClientConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class LxLettuceAutoConfigurationTest {
	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(LxLettuceAutoConfiguration.class));

	private final ApplicationContextRunner client = this.runner
		.withConfiguration(AutoConfigurations.of(DataRedisAutoConfiguration.class));

	@Test
	void singleUsesFiniteTimeoutsForSharedAndDedicatedConnections() {
		this.client.withPropertyValues(
			"spring.data.redis.host=single",
			"spring.data.redis.port=8031",
			"spring.data.redis.database=4",
			"spring.data.redis.lettuce.pool.max-active=12",
			"spring.data.redis.lettuce.pool.max-idle=4",
			"spring.data.redis.lettuce.pool.min-idle=2",
			"lucidx.redis.client.computation-threads=3"
		).run(context -> {
			assertThat(context).hasNotFailed();
			LettuceConnectionFactory factory = context.getBean(LettuceConnectionFactory.class);
			LettucePoolingClientConfiguration config = (LettucePoolingClientConfiguration) factory
					.getClientConfiguration();
			GenericObjectPoolConfig<StatefulConnection<?, ?>> pool = config.getPoolConfig();
			ClientOptions options = config.getClientOptions().orElseThrow();

			assertThat(factory.getHostName()).isEqualTo("single");
			assertThat(factory.getPort()).isEqualTo(8031);
			assertThat(factory.getDatabase()).isEqualTo(4);
			assertThat(factory.getShareNativeConnection()).isTrue();
			assertThat(pool.getMaxTotal()).isEqualTo(12);
			assertThat(pool.getMaxIdle()).isEqualTo(4);
			assertThat(pool.getMinIdle()).isEqualTo(2);
			assertThat(pool.getMaxWaitDuration()).isEqualTo(Duration.ofSeconds(3));
			assertThat(config.getCommandTimeout()).isEqualTo(Duration.ofSeconds(3));
			assertThat(options.getSocketOptions().getConnectTimeout()).isEqualTo(Duration.ofSeconds(3));
			assertThat(options.isAutoReconnect()).isTrue();
			assertThat(options.getReplayFilter().test(null)).isTrue();
			assertThat(options.getDisconnectedBehavior()).isEqualTo(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
			assertThat(context.getBean(ClientResources.class).computationThreadPoolSize()).isEqualTo(3);
		});
	}

	@Test
	void sentinelPreservesDatabaseAndSeparateCredentials() {
		this.client.withPropertyValues(
			"spring.data.redis.database=3",
			"spring.data.redis.sentinel.master=leader",
			"spring.data.redis.sentinel.nodes=one:26379,two:26379",
			"spring.data.redis.sentinel.username=discovery",
			"spring.data.redis.username=application",
			"spring.data.redis.ssl.enabled=true"
		).run(context -> {
			RedisSentinelConfiguration sentinel = context.getBean(LettuceConnectionFactory.class)
					.getSentinelConfiguration();

			assertThat(sentinel.getMaster().getName()).isEqualTo("leader");
			assertThat(sentinel.getSentinels()).hasSize(2);
			assertThat(sentinel.getDatabase()).isEqualTo(3);
			assertThat(sentinel.getSentinelUsername()).isEqualTo("discovery");
			assertThat(sentinel.getUsername()).isEqualTo("application");

			SentinelServersConfig redisson = LxRedisAutoConfiguration.redissonConfig(
				context.getBean(DataRedisProperties.class),
				context.getBean(LxRedisClientProperties.class)
			).useSentinelServers();

			assertThat(redisson.getSentinelUsername()).isEqualTo("discovery");
			assertThat(redisson.getUsername()).isEqualTo("application");
			assertThat(redisson.getDatabase()).isEqualTo(3);
			assertThat(redisson.getSentinelAddresses()).containsExactly("rediss://one:26379", "rediss://two:26379");
		});
	}

	@Test
	void clusterUsesRequestedRedirectLimit() {
		this.client.withPropertyValues(
			"spring.data.redis.cluster.nodes=one:6379,two:6379",
			"spring.data.redis.cluster.max-redirects=7"
		).run(context -> {
			LettuceConnectionFactory factory = context.getBean(LettuceConnectionFactory.class);
			ClientOptions options = factory.getClientConfiguration().getClientOptions().orElseThrow();

			assertThat(factory.getClusterConfiguration().getClusterNodes()).hasSize(2);
			assertThat(((ClusterClientOptions) options).getMaxRedirects()).isEqualTo(7);

			ClusterServersConfig redisson = LxRedisAutoConfiguration.redissonConfig(
				context.getBean(DataRedisProperties.class),
				context.getBean(LxRedisClientProperties.class)
			).useClusterServers();

			assertThat(redisson.getNodeAddresses()).containsExactly("redis://one:6379", "redis://two:6379");
			assertThat(redisson.getMasterConnectionPoolSize()).isEqualTo(8);
			assertThat(redisson.getSlaveConnectionPoolSize()).isEqualTo(8);
			assertThat(redisson.getRetryAttempts()).isZero();
		});
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"spring.data.redis.sentinel.master=overlap",
		"spring.data.redis.database=1",
		"spring.data.redis.cluster.max-redirects=0",
		"spring.data.redis.lettuce.pool.max-active=-1",
		"spring.data.redis.lettuce.pool.min-idle=9",
		"spring.data.redis.lettuce.pool.max-wait=-1ms",
		"spring.data.redis.timeout=0",
		"lucidx.redis.client.io-threads=1",
		"lucidx.redis.client.queue-capacity=-1",
		"lucidx.redis.client.reconnect-max=1ms"
	})
	void rejectsAmbiguousTopologyAndUnboundedResources(String invalid) {
		this.runner.withPropertyValues("spring.data.redis.cluster.nodes=localhost:6379", invalid)
			.run(context -> assertThat(context).hasFailed());
	}

	@Test
	void absentDriverOrDisabledStarterLeavesBootAlone() {
		this.runner.withClassLoader(new FilteredClassLoader("io.lettuce"))
			.run(context -> assertThat(context).doesNotHaveBean("lxRedisOptions"));
		this.runner.withPropertyValues("lucidx.redis.enabled=false")
			.run(context -> assertThat(context).doesNotHaveBean("lxRedisResources"));
	}

	@Test
	void backsOffForUserSuppliedConnectionFactory() {
		this.runner.withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
			.run(context -> assertThat(context).doesNotHaveBean("lxRedisOptions"));
	}
}
