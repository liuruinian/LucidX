package com.lucidx.gateway.auth;

import java.util.Set;

import com.lucidx.common.core.config.ProductionSettings;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public final class GatewayProductionConfigurationValidator implements InitializingBean {
	private static final Set<String> PUBLIC_PATHS = Set.of("/oauth2/**", "/login", "/connect/**",
		"/bff/**", "/ai-public/**", "/actuator/health/**", "/actuator/info", "/error");
	private final LxGatewayAuthProperties properties;
	private final Environment environment;

	public GatewayProductionConfigurationValidator(LxGatewayAuthProperties properties, Environment environment) {
		this.properties = properties;
		this.environment = environment;
	}

	@Override
	public void afterPropertiesSet() {
		if (!ProductionSettings.production(this.environment.getActiveProfiles(),
				this.environment.getDefaultProfiles())) {
			return;
		}
		ProductionSettings.marker("lucidx-gateway",
				this.environment.getProperty("spring.cloud.nacos.config.group", "LUCIDX"),
			this.environment.getProperty("lucidx.smoke.marker"));
		ProductionSettings.secret("INTERNAL_API_TOKEN",
				this.environment.getProperty("lucidx.gateway-auth.internal-token"));
		ProductionSettings.https("AUTH_ISSUER", this.properties.getIssuer());
		ProductionSettings.https("AUTH_JWKS_URI", this.properties.getJwksUri());
		if (!PUBLIC_PATHS.containsAll(this.properties.getPublicPaths())
			|| !"none".equalsIgnoreCase(this.environment.getProperty("server.forward-headers-strategy", "none"))
			|| !this.environment.getProperty("lucidx.gateway.enabled", Boolean.class, true)
			|| !this.environment.getProperty("lucidx.gateway.sanitize.enabled", Boolean.class, true)) {
			throw new IllegalStateException("网关放行路径或请求头净化策略不符合生产要求");
		}
	}
}
