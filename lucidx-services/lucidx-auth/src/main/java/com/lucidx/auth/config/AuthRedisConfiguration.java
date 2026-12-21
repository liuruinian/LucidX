package com.lucidx.auth.config;

import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisClusterConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration(proxyBeanMethods = false)
public class AuthRedisConfiguration {
    @Bean
    LettuceConnectionFactory authRedisConnectionFactory(DataRedisProperties properties) {
        RedisClusterConfiguration cluster = new RedisClusterConfiguration(properties.getCluster().getNodes());
        Integer redirects = properties.getCluster().getMaxRedirects();
        cluster.setMaxRedirects(redirects == null ? 3 : redirects);
        if (properties.getUsername() != null) cluster.setUsername(properties.getUsername());
        if (properties.getPassword() != null) cluster.setPassword(properties.getPassword());
        return new LettuceConnectionFactory(cluster);
    }

    @Bean
    StringRedisTemplate authStringRedisTemplate(LettuceConnectionFactory factory) {
        return new StringRedisTemplate(factory);
    }
}
