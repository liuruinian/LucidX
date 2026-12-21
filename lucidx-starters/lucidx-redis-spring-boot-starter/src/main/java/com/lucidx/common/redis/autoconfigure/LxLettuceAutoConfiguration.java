package com.lucidx.common.redis.autoconfigure;

import java.util.concurrent.TimeUnit;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.cluster.ClusterClientOptions;
import io.lettuce.core.resource.Delay;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.redis.autoconfigure.ClientResourcesBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.PropertySource;
import org.springframework.data.redis.connection.RedisConnectionFactory;

@AutoConfiguration(before = DataRedisAutoConfiguration.class)
@ConditionalOnClass({ClientOptions.class, RedisConnectionFactory.class})
@ConditionalOnMissingBean(RedisConnectionFactory.class)
@ConditionalOnProperty(prefix = "lucidx.redis", name = "enabled", matchIfMissing = true)
@PropertySource("classpath:/META-INF/lucidx/redis-defaults.properties")
@EnableConfigurationProperties({DataRedisProperties.class, LxRedisClientProperties.class})
public class LxLettuceAutoConfiguration {
	@Bean
	@ConditionalOnMissingBean(name = "lxRedisResources")
	ClientResourcesBuilderCustomizer lxRedisResources(LxRedisClientProperties limits) {
		return builder -> builder
			.ioThreadPoolSize(limits.ioThreads())
			.computationThreadPoolSize(limits.computationThreads())
			.reconnectDelay(Delay.equalJitter(
				limits.reconnectMin(),
				limits.reconnectMax(),
				limits.reconnectMin().toMillis(),
				TimeUnit.MILLISECONDS
			));
	}

	@Bean
	@ConditionalOnMissingBean(name = "lxRedisOptions")
	LettuceClientOptionsBuilderCustomizer lxRedisOptions(
		DataRedisProperties connection, LxRedisClientProperties limits) {
		LxRedisClientProperties.validate(connection);
		return builder -> {
			// 只重连传输层。Lettuce 的过滤器返回 true 表示排除重放，避免重复消费验证码或覆盖撤销状态。
			builder.autoReconnect(true)
				.replayFilter(command -> true)
				.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
				.requestQueueSize(limits.queueCapacity());
			if (builder instanceof ClusterClientOptions.Builder cluster && connection.getCluster() != null) {
				Integer redirects = connection.getCluster().getMaxRedirects();
				cluster.maxRedirects(redirects == null ? 3 : redirects);
			}
		};
	}
}
