package com.lucidx.common.redis.autoconfigure;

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
import org.redisson.config.ClusterServersConfig;
import org.redisson.config.Config;
import org.redisson.config.SentinelServersConfig;
import org.redisson.config.SingleServerConfig;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;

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
@EnableConfigurationProperties({LxRedisProperties.class, RedisProperties.class})
public class LxRedisAutoConfiguration {

    /** 框架统一模板的 Bean 名；业务注入时用 {@code @Qualifier} 指定它，避免与 Boot 默认模板混淆 */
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
        GenericJackson2JsonRedisSerializer valueSerializer = new GenericJackson2JsonRedisSerializer(valueObjectMapper());
        template.setValueSerializer(valueSerializer);
        template.setHashValueSerializer(valueSerializer);
        template.afterPropertiesSet();
        return template;
    }

    @Bean(destroyMethod = "shutdown")
    @ConditionalOnMissingBean
    public RedissonClient lxRedissonClient(RedisProperties redisProperties) {
        return Redisson.create(redissonConfig(redisProperties));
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
     * 这也是为什么缓存库必须是内部可信的——开启 default typing 后不要往同一个库写外部数据。</p>
     */
    private ObjectMapper valueObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        // 保留原始时区偏移：默认会把 OffsetDateTime 归一化成 UTC，
        // 缓存取回后与写入值 "不相等"（同一时刻、不同偏移），排查时极易误判为缓存写坏
        mapper.disable(DeserializationFeature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE);
        mapper.activateDefaultTypingAsProperty(
                BasicPolymorphicTypeValidator.builder().allowIfBaseType(Object.class).build(),
                ObjectMapper.DefaultTyping.EVERYTHING,
                "@class");
        return mapper;
    }

    private Config redissonConfig(RedisProperties properties) {
        Config config = new Config();
        RedisProperties.Cluster cluster = properties.getCluster();
        RedisProperties.Sentinel sentinel = properties.getSentinel();

        if (cluster != null && cluster.getNodes() != null && !cluster.getNodes().isEmpty()) {
            ClusterServersConfig clusterConfig = config.useClusterServers();
            cluster.getNodes().forEach(node -> clusterConfig.addNodeAddress(withScheme(node)));
            applyCommon(clusterConfig, properties);
        } else if (sentinel != null && sentinel.getNodes() != null && !sentinel.getNodes().isEmpty()) {
            SentinelServersConfig sentinelConfig = config.useSentinelServers();
            sentinelConfig.setMasterName(sentinel.getMaster());
            sentinel.getNodes().forEach(node -> sentinelConfig.addSentinelAddress(withScheme(node)));
            applyCommon(sentinelConfig, properties);
        } else {
            SingleServerConfig singleServer = config.useSingleServer()
                    .setAddress(withScheme(properties.getHost() + ":" + properties.getPort()))
                    .setDatabase(properties.getDatabase());
            applyCommon(singleServer, properties);
        }
        return config;
    }

    private void applyCommon(BaseConfig<?> baseConfig, RedisProperties properties) {
        if (properties.getUsername() != null && !properties.getUsername().isBlank()) {
            baseConfig.setUsername(properties.getUsername());
        }
        if (properties.getPassword() != null && !properties.getPassword().isBlank()) {
            baseConfig.setPassword(properties.getPassword());
        }
        if (properties.getTimeout() != null) {
            baseConfig.setTimeout((int) properties.getTimeout().toMillis());
        }
        if (properties.getConnectTimeout() != null) {
            baseConfig.setConnectTimeout((int) properties.getConnectTimeout().toMillis());
        }
        if (properties.getClientName() != null && !properties.getClientName().isBlank()) {
            baseConfig.setClientName(properties.getClientName());
        }
    }

    private String withScheme(String node) {
        String trimmed = node.trim();
        return trimmed.contains("://") ? trimmed : "redis://" + trimmed;
    }
}
