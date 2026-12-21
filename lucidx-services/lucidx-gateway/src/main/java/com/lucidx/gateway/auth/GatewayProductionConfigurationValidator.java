package com.lucidx.gateway.auth;
import java.util.Set;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.lucidx.common.core.config.ProductionSettings;

@Component
public final class GatewayProductionConfigurationValidator implements InitializingBean {
    private static final Set<String> PUBLIC_PATHS = Set.of("/oauth2/**", "/login", "/connect/**",
        "/bff/**", "/actuator/health/**", "/actuator/info", "/error");
    private final LxGatewayAuthProperties properties;
    private final Environment environment;

    public GatewayProductionConfigurationValidator(LxGatewayAuthProperties properties, Environment environment) {
        this.properties = properties;
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        if (!ProductionSettings.production(environment.getActiveProfiles(), environment.getDefaultProfiles())) {
            return;
        }
        ProductionSettings.marker("lucidx-gateway", environment.getProperty("spring.cloud.nacos.config.group", "LUCIDX"),
            environment.getProperty("lucidx.smoke.marker"));
        ProductionSettings.secret("INTERNAL_API_TOKEN", environment.getProperty("lucidx.gateway-auth.internal-token"));
        ProductionSettings.https("AUTH_ISSUER", properties.getIssuer());
        ProductionSettings.https("AUTH_JWKS_URI", properties.getJwksUri());
        if (!PUBLIC_PATHS.containsAll(properties.getPublicPaths())
            || !"none".equalsIgnoreCase(environment.getProperty("server.forward-headers-strategy", "none"))
            || !environment.getProperty("lucidx.gateway.enabled", Boolean.class, true)
            || !environment.getProperty("lucidx.gateway.sanitize.enabled", Boolean.class, true)) {
            throw new IllegalStateException("网关放行路径或请求头净化策略不符合生产要求");
        }
    }
}
