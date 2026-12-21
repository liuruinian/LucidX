package com.lucidx.bff.config;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import com.lucidx.common.core.config.ProductionSettings;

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
        if (!ProductionSettings.production(environment.getActiveProfiles(), environment.getDefaultProfiles())) {
            return;
        }
        ProductionSettings.marker("lucidx-bff", environment.getProperty("spring.cloud.nacos.config.group", "LUCIDX"),
            environment.getProperty("lucidx.smoke.marker"));
        var auth = properties.getAuth();
        ProductionSettings.secret("BFF 客户端密钥", auth.getClientSecret());
        ProductionSettings.secret("INTERNAL_API_TOKEN", auth.getInternalToken());
        if (auth.getClientSecret().equals(auth.getInternalToken())) {
            throw new IllegalStateException("客户端与内部令牌须独立");
        }
        if (!"none".equalsIgnoreCase(environment.getProperty("server.forward-headers-strategy", "none"))) {
            throw new IllegalStateException("必须保留原始对端地址");
        }
        if (!properties.isCookieSecure()) {
            throw new IllegalStateException("生产环境必须启用 Secure 会话 Cookie");
        }
        if (properties.getSessionCookieName() == null || !properties.getSessionCookieName().startsWith("__Host-")) {
            throw new IllegalStateException("生产环境会话 Cookie 必须使用 __Host- 前缀");
        }
        ProductionSettings.https("BFF_AUTH_REDIRECT_URI", auth.getRedirectUri());
        ProductionSettings.https("BFF_AUTH_JWKS_URI", auth.getJwksUri());
        ProductionSettings.https("AUTH_ISSUER", auth.getIssuer());
        if (properties.getAllowedOrigins().isEmpty()) {
            throw new IllegalStateException("必须配置 HTTPS 来源");
        }
        for (String origin : properties.getAllowedOrigins()) {
            var uri = ProductionSettings.https("BFF_ALLOWED_ORIGINS", origin);
            if (!uri.getPath().isEmpty() || uri.getRawQuery() != null) {
                throw new IllegalStateException("BFF_ALLOWED_ORIGINS 仅允许来源地址");
            }
        }
        if (!environment.getProperty("lucidx.audit.durability-confirmed", Boolean.class, false)) {
            throw new IllegalStateException("请确认审计 Redis 持久化");
        }
    }
}
