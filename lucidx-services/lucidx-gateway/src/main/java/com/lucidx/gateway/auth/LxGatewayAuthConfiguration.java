package com.lucidx.gateway.auth;

import java.time.Duration;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.lucidx.common.resilience.BoundedWebClients;
import com.lucidx.common.resilience.Target;

import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * 网关鉴权装配。
 */
@Configuration(proxyBeanMethods = false)
public class LxGatewayAuthConfiguration {

	@Bean
	public HttpClientCustomizer lxProxyTransport() {
		// 网关也会代理 OAuth2 POST，底层连接复位不能自动重发请求。
		return client -> client.disableRetry(true).followRedirect(false);
	}

	@Bean
	public ReactiveJwtDecoder lxReactiveJwtDecoder(LxGatewayAuthProperties properties, BoundedWebClients clients) {
		// 用响应式解码器：WebFlux 线程里不能做阻塞式 JWKS 拉取
		NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(properties.getJwksUri())
			.webClient(clients.build(Target.JWKS, WebClient.builder()))
			.build();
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
