package com.lucidx.bff.config;

import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisClusterConfiguration;
import org.springframework.data.redis.connection.RedisNode;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;

@Configuration(proxyBeanMethods = false)
public class BffRedisConfiguration {
    @Bean
    com.fasterxml.jackson.databind.ObjectMapper bffObjectMapper() {
        return new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules();
    }

    @Bean
    LettuceConnectionFactory bffRedisConnectionFactory(DataRedisProperties properties) {
        RedisClusterConfiguration cluster = new RedisClusterConfiguration(properties.getCluster().getNodes());
        Integer redirects = properties.getCluster().getMaxRedirects();
        cluster.setMaxRedirects(redirects == null ? 3 : redirects);
        if (properties.getUsername() != null) cluster.setUsername(properties.getUsername());
        if (properties.getPassword() != null) cluster.setPassword(properties.getPassword());
        return new LettuceConnectionFactory(cluster);
    }

    @Bean
    @Primary
    ReactiveStringRedisTemplate bffReactiveStringRedisTemplate(LettuceConnectionFactory factory) {
        return new ReactiveStringRedisTemplate(factory);
    }
}
