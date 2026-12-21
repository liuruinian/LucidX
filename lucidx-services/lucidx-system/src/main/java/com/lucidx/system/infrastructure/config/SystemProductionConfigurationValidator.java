package com.lucidx.system.infrastructure.config;

import com.lucidx.common.core.config.ProductionSettings;
import com.lucidx.system.config.ApiKeyProperties;
import com.lucidx.system.infrastructure.security.InternalApiProperties;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public final class SystemProductionConfigurationValidator implements InitializingBean {
	private final InternalApiProperties internal;
	private final ApiKeyProperties api;
	private final Environment environment;

	public SystemProductionConfigurationValidator(InternalApiProperties internal, ApiKeyProperties api,
			Environment environment) {
		this.internal = internal;
		this.api = api;
		this.environment = environment;
	}

	@Override
	public void afterPropertiesSet() {
		if (!ProductionSettings.production(this.environment.getActiveProfiles(),
				this.environment.getDefaultProfiles())) {
			return;
		}
		ProductionSettings.marker("lucidx-system",
			this.environment.getProperty("spring.cloud.nacos.config.group", "LUCIDX"),
			this.environment.getProperty("lucidx.smoke.marker"));
		if (!this.internal.isEnabled() || !"/internal/".equals(this.internal.getPathPrefix())) {
			throw new IllegalStateException("生产环境必须保护 /internal 路径");
		}
		ProductionSettings.secret("INTERNAL_API_TOKEN", this.internal.getToken());
		ProductionSettings.secret("APISIX_ADMIN_KEY", this.api.getApisixAdminKey());
		if (this.internal.getToken().equals(this.api.getApisixAdminKey())) {
			throw new IllegalStateException("APISIX 必须使用独立凭据");
		}
		ProductionSettings.https("APISIX_ADMIN_URL", this.api.getApisixAdminUrl());
		ProductionSettings.https("APISIX_GATEWAY_URL", this.api.getApisixGatewayUrl());
		ProductionSettings.masterKey(this.api.getMasterKey());
		ProductionSettings.https("AUTH_ISSUER",
			this.environment.getProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri"));
		ProductionSettings.https("JWT_JWK_SET_URI",
			this.environment.getProperty("spring.security.oauth2.resourceserver.jwt.jwk-set-uri"));
	}
}
