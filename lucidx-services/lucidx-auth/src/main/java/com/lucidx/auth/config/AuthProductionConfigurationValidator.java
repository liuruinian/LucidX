package com.lucidx.auth.config;

import java.util.HashSet;
import java.util.Set;

import com.lucidx.common.core.config.ProductionSettings;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public final class AuthProductionConfigurationValidator implements InitializingBean {
	private final LxAuthProperties properties;
	private final Environment environment;

	public AuthProductionConfigurationValidator(LxAuthProperties properties, Environment environment) {
		this.properties = properties;
		this.environment = environment;
	}

	@Override
	public void afterPropertiesSet() {
		if (!ProductionSettings.production(this.environment.getActiveProfiles(),
				this.environment.getDefaultProfiles())) {
			return;
		}
		ProductionSettings.marker("lucidx-auth", this.environment.getProperty("spring.cloud.nacos.config.group",
				"LUCIDX"),
			this.environment.getProperty("lucidx.smoke.marker"));
		ProductionSettings.secret("INTERNAL_API_TOKEN", this.properties.getInternalToken());
		if (!this.environment.getProperty("lucidx.audit.durability-confirmed", Boolean.class, false)) {
			throw new IllegalStateException("请确认审计 Redis 持久化");
		}
		if (this.properties.getJwkFile() == null || this.properties.getJwkFile().isBlank()) {
			throw new IllegalStateException("必须配置共享 AUTH_JWK_FILE");
		}
		if (ProductionSettings.https("AUTH_ISSUER", this.properties.getIssuer()).getRawQuery() != null) {
			throw new IllegalStateException("AUTH_ISSUER 不允许查询串");
		}
		if (this.properties.getClients().get("bff") == null) {
			throw new IllegalStateException("缺少 BFF 客户端配置");
		}
		Set<String> secrets = new HashSet<String>();
		secrets.add(this.properties.getInternalToken());
		this.properties.getClients().forEach((name, client) -> {
			ProductionSettings.secret("lucidx.auth.clients." + name + ".client-secret", client.getClientSecret());
			if (!secrets.add(client.getClientSecret())) {
				throw new IllegalStateException("客户端密钥与内部令牌不能复用");
			}
			for (String grant : client.getGrantTypes()) {
				if ("password".equalsIgnoreCase(grant.trim()) && !this.properties.isPasswordGrantEnabled()) {
					throw new IllegalStateException("生产环境未明确启用 password grant");
				}
				if ("authorization_code".equalsIgnoreCase(grant.trim())
					&& (!client.isRequireProofKey() || client.getRedirectUris().isEmpty())) {
					throw new IllegalStateException("授权码模式必须启用 PKCE 并提供回调地址");
				}
			}
			client.getRedirectUris().forEach(uri -> ProductionSettings.https("redirect-uri", uri));
			client.getPostLogoutRedirectUris().forEach(uri -> ProductionSettings.https("post-logout-redirect-uri",
					uri));
		});
	}
}
