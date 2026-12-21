package com.lucidx.bff.config;

import java.net.URI;

import com.lucidx.common.core.config.ProductionSettings;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public final class BffProductionConfigurationValidator implements InitializingBean {
	private final LxBffProperties properties;
	private final Environment environment;

	public BffProductionConfigurationValidator(LxBffProperties properties, Environment environment) {
		this.properties = properties;
		this.environment = environment;
	}

	@Override
	public void afterPropertiesSet() {
		if (!ProductionSettings.production(this.environment.getActiveProfiles(),
				this.environment.getDefaultProfiles())) {
			return;
		}
		ProductionSettings.marker("lucidx-bff", this.environment.getProperty("spring.cloud.nacos.config.group",
				"LUCIDX"),
			this.environment.getProperty("lucidx.smoke.marker"));
		LxBffProperties.Auth auth = this.properties.getAuth();
		ProductionSettings.secret("BFF 客户端密钥", auth.getClientSecret());
		ProductionSettings.secret("INTERNAL_API_TOKEN", auth.getInternalToken());
		if (auth.getClientSecret().equals(auth.getInternalToken())) {
			throw new IllegalStateException("客户端与内部令牌须独立");
		}
		if (!"none".equalsIgnoreCase(this.environment.getProperty("server.forward-headers-strategy", "none"))) {
			throw new IllegalStateException("必须保留原始对端地址");
		}
		if (!this.properties.isCookieSecure()) {
			throw new IllegalStateException("生产环境必须启用 Secure 会话 Cookie");
		}
		if (this.properties.getSessionCookieName() == null || !this.properties.getSessionCookieName()
				.startsWith("__Host-")) {
			throw new IllegalStateException("生产环境会话 Cookie 必须使用 __Host- 前缀");
		}
		ProductionSettings.https("BFF_AUTH_REDIRECT_URI", auth.getRedirectUri());
		ProductionSettings.https("BFF_AUTH_JWKS_URI", auth.getJwksUri());
		ProductionSettings.https("AUTH_ISSUER", auth.getIssuer());
		if (this.properties.getAllowedOrigins().isEmpty()) {
			throw new IllegalStateException("必须配置 HTTPS 来源");
		}
		for (String origin : this.properties.getAllowedOrigins()) {
			URI uri = ProductionSettings.https("BFF_ALLOWED_ORIGINS", origin);
			if (!uri.getPath().isEmpty() || uri.getRawQuery() != null) {
				throw new IllegalStateException("BFF_ALLOWED_ORIGINS 仅允许来源地址");
			}
		}
		if (!this.environment.getProperty("lucidx.audit.durability-confirmed", Boolean.class, false)) {
			throw new IllegalStateException("请确认审计 Redis 持久化");
		}
	}
}
