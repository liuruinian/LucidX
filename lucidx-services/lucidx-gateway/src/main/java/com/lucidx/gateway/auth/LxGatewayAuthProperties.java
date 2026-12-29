package com.lucidx.gateway.auth;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 网关鉴权配置，前缀 {@code lucidx.gateway-auth}。
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.gateway-auth")
public class LxGatewayAuthProperties {

	/**
	 * 免鉴权路径（Ant 风格）：登录/换令牌/健康检查
	 */
	private List<@Pattern(regexp = "/(?![*]{1,2}$).*") String> publicPaths = List.of(
		"/oauth2/**", "/login", "/connect/**", "/bff/**", "/ai-public/**", "/actuator/health/**",
		"/actuator/info", "/error");

	/**
	 * auth 的 JWKS 地址（内网直连，避免验签走网关造成回环）
	 */
	@NotBlank
	private String jwksUri = "http://127.0.0.1:8081/oauth2/jwks";

	/**
	 * 黑名单 key 前缀，实际 key = 前缀 + jti
	 */
	@NotBlank
	private String blacklistKeyPrefix = "lucidx:gateway:blacklist:";

	/**
	 * 验签结果本地缓存秒数：短 TTL，撤销依赖黑名单而不是等缓存过期
	 */
	@PositiveOrZero
	private long jwtCacheSeconds = 60;

	@NotBlank
	private String issuer = "http://127.0.0.1:8081";

	public String getIssuer() {
		return this.issuer;
	}

	public void setIssuer(String issuer) {
		this.issuer = issuer;
	}

	public List<String> getPublicPaths() {
		return this.publicPaths;
	}

	public void setPublicPaths(@Nullable List<String> publicPaths) {
		this.publicPaths = publicPaths == null ? List.of() : List.copyOf(publicPaths);
	}

	public String getJwksUri() {
		return this.jwksUri;
	}

	public void setJwksUri(String jwksUri) {
		this.jwksUri = jwksUri;
	}

	public String getBlacklistKeyPrefix() {
		return this.blacklistKeyPrefix;
	}

	public void setBlacklistKeyPrefix(String blacklistKeyPrefix) {
		this.blacklistKeyPrefix = blacklistKeyPrefix;
	}

	public long getJwtCacheSeconds() {
		return this.jwtCacheSeconds;
	}

	public void setJwtCacheSeconds(long jwtCacheSeconds) {
		this.jwtCacheSeconds = jwtCacheSeconds;
	}
}
