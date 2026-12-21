package com.lucidx.system.infrastructure.config;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.lucidx.common.core.config.ProductionSettings;
import com.lucidx.system.infrastructure.security.InternalApiProperties;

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
        if (!ProductionSettings.production(environment.getActiveProfiles(), environment.getDefaultProfiles())) {
            return;
        }
        ProductionSettings.marker("lucidx-system", environment.getProperty("spring.cloud.nacos.config.group", "LUCIDX"),
            environment.getProperty("lucidx.smoke.marker"));
        if (!internal.isEnabled() || !"/internal/".equals(internal.getPathPrefix())) {
            throw new IllegalStateException("生产环境必须保护 /internal 路径");
        }
        ProductionSettings.secret("INTERNAL_API_TOKEN", internal.getToken());
        ProductionSettings.secret("APISIX_ADMIN_KEY", api.getApisixAdminKey());
        if (internal.getToken().equals(api.getApisixAdminKey())) {
            throw new IllegalStateException("APISIX 必须使用独立凭据");
        }
        ProductionSettings.masterKey(environment.getProperty("lucidx.apikey.master-key"));
        ProductionSettings.https("AUTH_ISSUER",
            environment.getProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri"));
        ProductionSettings.https("JWT_JWK_SET_URI",
            environment.getProperty("spring.security.oauth2.resourceserver.jwt.jwk-set-uri"));
    }
}
