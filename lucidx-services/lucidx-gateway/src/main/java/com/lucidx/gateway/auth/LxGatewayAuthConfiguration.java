package com.lucidx.gateway.auth;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;

import java.time.Duration;

/**
 * 网关鉴权装配。
 */
@Configuration(proxyBeanMethods = false)
public class LxGatewayAuthConfiguration {

    @Bean
    public ReactiveJwtDecoder lxReactiveJwtDecoder(LxGatewayAuthProperties properties) {
        // 用响应式解码器：WebFlux 线程里不能做阻塞式 JWKS 拉取
        var decoder = NimbusReactiveJwtDecoder.withJwkSetUri(properties.getJwksUri()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.getIssuer()));
        return decoder;
    }

    @Bean
    public LxTokenBlacklist lxTokenBlacklist(ReactiveStringRedisTemplate redisTemplate,
                                             LxGatewayAuthProperties properties) {
        return new RedisTokenBlacklist(redisTemplate, properties.getBlacklistKeyPrefix());
    }

    @Bean
    public LxGatewayAuthFilter lxGatewayAuthFilter(ReactiveJwtDecoder jwtDecoder,
                                                   LxTokenBlacklist blacklist,
                                                   LxGatewayAuthProperties properties) {
        Cache<String, Jwt> cache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofSeconds(properties.getJwtCacheSeconds()))
            .build();
        return new LxGatewayAuthFilter(properties.getPublicPaths(), jwtDecoder, blacklist, cache);
    }
}
