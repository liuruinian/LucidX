package com.lucidx.common.redis.autoconfigure;

import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.lucidx.common.redis.lock.LxLock;
import com.lucidx.common.redis.property.LxRedisProperties;
import com.lucidx.common.redis.serializer.TenantAwareKeySerializer;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.BaseConfig;
import org.redisson.config.BaseMasterSlaveServersConfig;
import org.redisson.config.ClusterServersConfig;
import org.redisson.config.Config;
import org.redisson.config.EqualJitterDelay;
import org.redisson.config.SentinelServersConfig;
import org.redisson.config.SingleServerConfig;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.util.StringUtils;

/**
 * Redis starter 自动装配。
 *
 * <p>连接参数全部来自 Spring Boot 标准的 {@code spring.data.redis.*}（Nacos 的
 * {@code shared-redis.yaml} 已经按这个结构写好），本 starter 只负责序列化口径、租户
 * key 前缀与分布式锁。</p>
 */
@AutoConfiguration
@ConditionalOnClass({RedisTemplate.class, RedisConnectionFactory.class, RedissonClient.class})
@ConditionalOnProperty(prefix = "lucidx.redis", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties({LxRedisProperties.class, DataRedisProperties.class, LxRedisClientProperties.class})
public class LxRedisAutoConfiguration {
	private static final Pattern JDK_CACHE_TYPES = Pattern.compile(
		"java[.]lang[.](String|Boolean|Integer|Long|Double|Float|Short|Byte|Character)"
			+ "|java[.]math[.](BigDecimal|BigInteger)|java[.]time[.][A-Za-z]+"
			+ "|java[.]util[.](UUID|ArrayList|HashMap|LinkedHashMap|HashSet|LinkedHashSet|ImmutableCollections[^.]+)"
	);

	/**
	 * 框架统一模板的 Bean 名；业务注入时用 {@code @Qualifier} 指定它，避免与 Boot 默认模板混淆
	 */
	public static final String TEMPLATE_BEAN_NAME = "lxRedisTemplate";

	@Bean(name = TEMPLATE_BEAN_NAME)
	@ConditionalOnMissingBean(name = TEMPLATE_BEAN_NAME)
	public RedisTemplate<String, Object> lxRedisTemplate(RedisConnectionFactory connectionFactory,
														 LxRedisProperties properties) {
		RedisTemplate<String, Object> template = new RedisTemplate<>();
		template.setConnectionFactory(connectionFactory);
		// key 侧带上租户段；value 侧用 JSON（带类型信息，才能原样取回对象）
		template.setKeySerializer(new TenantAwareKeySerializer(properties));
		template.setHashKeySerializer(new TenantAwareKeySerializer(properties));
		Jackson2JsonRedisSerializer<Object> valueSerializer =
			new Jackson2JsonRedisSerializer<>(valueObjectMapper(), Object.class);
		template.setValueSerializer(valueSerializer);
		template.setHashValueSerializer(valueSerializer);
		template.afterPropertiesSet();
		return template;
	}

	@Bean(destroyMethod = "shutdown")
	@ConditionalOnMissingBean
	public RedissonClient lxRedissonClient(DataRedisProperties redisProperties, LxRedisClientProperties limits) {
		return Redisson.create(redissonConfig(redisProperties, limits));
	}

	@Bean
	@ConditionalOnMissingBean
	public LxLock lxLock(RedissonClient redissonClient, LxRedisProperties properties) {
		return new LxLock(redissonClient, properties);
	}

	/**
	 * 缓存值统一的 JSON 口径：带类型信息 + 支持 {@code java.time}。
	 *
	 * <p>类型信息是必需的：不带它就取不回具体类型，缓存对象只能当 {@code LinkedHashMap} 用。
	 * 用 {@code EVERYTHING} 而不是 {@code NON_FINAL}：record / 不可变类都是 final，
	 * 用 NON_FINAL 时它们不会被写入类型信息，取回来就退化成 Map。
	 * 只接受平台类型和明确允许的 JDK 值类型，缓存仍须使用独立受信账号。</p>
	 */
	@SuppressWarnings("deprecation")
	private ObjectMapper valueObjectMapper() {
		ObjectMapper mapper = new ObjectMapper();
		mapper.registerModule(new JavaTimeModule());
		mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
		// 保留原始时区偏移：默认会把 OffsetDateTime 归一化成 UTC，
		// 缓存取回后与写入值 "不相等"（同一时刻、不同偏移），排查时极易误判为缓存写坏
		mapper.disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE);
		mapper.activateDefaultTypingAsProperty(
			BasicPolymorphicTypeValidator.builder()
				.allowIfSubType("com.lucidx.")
				.allowIfSubType(JDK_CACHE_TYPES)
				.build(),
			ObjectMapper.DefaultTyping.EVERYTHING,
			"@class");
		return mapper;
	}

	static Config redissonConfig(DataRedisProperties properties, LxRedisClientProperties limits) {
		LxRedisClientProperties.validate(properties);
		if (properties.getSsl().getBundle() != null) {
			throw new IllegalArgumentException("Named Redis TLS bundles require a custom RedissonClient");
		}

		Config config = new Config()
			.setThreads(limits.computationThreads())
			.setNettyThreads(limits.ioThreads());
		String scheme = properties.getSsl().isEnabled() ? "rediss://" : "redis://";
		DataRedisProperties.Pool pool = properties.getLettuce().getPool();
		DataRedisProperties.Cluster cluster = properties.getCluster();
		DataRedisProperties.Sentinel sentinel = properties.getSentinel();

		if (cluster != null) {
			ClusterServersConfig servers = config.useClusterServers();
			cluster.getNodes().forEach(node -> servers.addNodeAddress(scheme + node.trim()));
			applyReplicaPool(servers, pool);
			applyCommon(servers, properties, limits);
		}
		else if (sentinel != null) {
			SentinelServersConfig servers = config.useSentinelServers()
				.setMasterName(sentinel.getMaster())
				.setDatabase(properties.getDatabase());
			sentinel.getNodes().forEach(node -> servers.addSentinelAddress(scheme + node.trim()));
			if (StringUtils.hasText(sentinel.getUsername())) {
				servers.setSentinelUsername(sentinel.getUsername());
			}
			if (StringUtils.hasText(sentinel.getPassword())) {
				servers.setSentinelPassword(sentinel.getPassword());
			}
			applyReplicaPool(servers, pool);
			applyCommon(servers, properties, limits);
		}
		else {
			SingleServerConfig single = config.useSingleServer()
				.setAddress(scheme + properties.getHost() + ":" + properties.getPort())
				.setDatabase(properties.getDatabase())
				.setConnectionPoolSize(pool.getMaxActive())
				.setConnectionMinimumIdleSize(pool.getMinIdle())
				.setSubscriptionConnectionPoolSize(pool.getMaxActive())
				.setSubscriptionConnectionMinimumIdleSize(Math.min(1, pool.getMinIdle()));
			applyCommon(single, properties, limits);
		}
		return config;
	}

	private static void applyReplicaPool(BaseMasterSlaveServersConfig<?> servers, DataRedisProperties.Pool pool) {
		servers.setMasterConnectionPoolSize(pool.getMaxActive());
		servers.setMasterConnectionMinimumIdleSize(pool.getMinIdle());
		servers.setSlaveConnectionPoolSize(pool.getMaxActive());
		servers.setSlaveConnectionMinimumIdleSize(pool.getMinIdle());
		servers.setSubscriptionConnectionPoolSize(pool.getMaxActive());
		servers.setSubscriptionConnectionMinimumIdleSize(Math.min(1, pool.getMinIdle()));
	}

	private static void applyCommon(
		BaseConfig<?> config,
		DataRedisProperties properties,
		LxRedisClientProperties limits
	) {
		if (StringUtils.hasText(properties.getUsername())) {
			config.setUsername(properties.getUsername());
		}
		if (StringUtils.hasText(properties.getPassword())) {
			config.setPassword(properties.getPassword());
		}
		if (StringUtils.hasText(properties.getClientName())) {
			config.setClientName(properties.getClientName());
		}
		config.setTimeout(Math.toIntExact(properties.getTimeout().toMillis()));
		config.setConnectTimeout(Math.toIntExact(properties.getConnectTimeout().toMillis()));
		config.setRetryAttempts(0);
		config.setReconnectionDelay(new EqualJitterDelay(limits.reconnectMin(), limits.reconnectMax()));
	}
}
