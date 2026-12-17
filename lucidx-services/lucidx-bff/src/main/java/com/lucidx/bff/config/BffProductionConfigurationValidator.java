package com.lucidx.bff.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;

@Component
public class BffProductionConfigurationValidator implements ApplicationRunner {

    private static final String DEFAULT_DEVELOPMENT_SECRET = "lucidx-bff-dev-secret";
    private static final Set<String> PRODUCTION_PROFILES = Set.of("prod", "production");

    private final LxBffProperties properties;
    private final Environment environment;

    public BffProductionConfigurationValidator(LxBffProperties properties, Environment environment) {
        this.properties = properties;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean production = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(PRODUCTION_PROFILES::contains);
        if (!production) return;

        String clientSecret = properties.getAuth().getClientSecret();
        if (clientSecret == null || clientSecret.isBlank()
                || DEFAULT_DEVELOPMENT_SECRET.equals(clientSecret)) {
            throw new IllegalStateException("生产环境必须注入非默认的 BFF 客户端密钥");
        }
        if (properties.getAuth().getInternalToken() == null
                || properties.getAuth().getInternalToken().isBlank()) {
            throw new IllegalStateException("生产环境必须注入服务间内部令牌");
        }
        if (!properties.isCookieSecure()) {
            throw new IllegalStateException("生产环境必须启用 Secure 会话 Cookie");
        }
        if (!properties.getSessionCookieName().startsWith("__Host-")) {
            throw new IllegalStateException("生产环境会话 Cookie 必须使用 __Host- 前缀");
        }
    }
}
