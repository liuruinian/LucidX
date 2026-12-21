package com.lucidx.bff.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BffProductionConfigurationValidatorTest {

    @Test
    void developmentAllowsLocalDefaults() {
        LxBffProperties properties = new LxBffProperties();
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("dev");

        assertThatCode(() -> new BffProductionConfigurationValidator(properties, environment).afterPropertiesSet())
            .doesNotThrowAnyException();
    }

    @Test
    void productionRejectsDefaultClientSecret() {
        LxBffProperties properties = new LxBffProperties();
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("lucidx.smoke.marker", "lucidx-bff.yaml@LUCIDX");
        environment.setProperty("lucidx.audit.durability-confirmed", "true");

        assertThatThrownBy(() -> new BffProductionConfigurationValidator(properties, environment).afterPropertiesSet())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("客户端密钥");
    }

    @Test
    void productionRejectsInsecureCookie() {
        LxBffProperties properties = validProductionProperties();
        properties.setCookieSecure(false);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("lucidx.smoke.marker", "lucidx-bff.yaml@LUCIDX");
        environment.setProperty("lucidx.audit.durability-confirmed", "true");

        assertThatThrownBy(() -> new BffProductionConfigurationValidator(properties, environment).afterPropertiesSet())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("Secure");
    }

    @Test
    void productionAcceptsExplicitSecureConfiguration() {
        LxBffProperties properties = validProductionProperties();
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        environment.setProperty("lucidx.smoke.marker", "lucidx-bff.yaml@LUCIDX");
        environment.setProperty("lucidx.audit.durability-confirmed", "true");

        assertThatCode(() -> new BffProductionConfigurationValidator(properties, environment).afterPropertiesSet())
            .doesNotThrowAnyException();
    }

    @Test
    void cloudRejectsWrongMarkerAndInsecureOrigins() {
        var props = validProductionProperties();
        var env = new MockEnvironment();
        env.setActiveProfiles("cloud");
        env.setProperty("lucidx.audit.durability-confirmed", "true");
        var guard = new BffProductionConfigurationValidator(props, env);
        assertThatThrownBy(guard::afterPropertiesSet).hasMessageContaining("marker");
        env.setProperty("lucidx.smoke.marker", "lucidx-bff.yaml@LUCIDX");
        guard.afterPropertiesSet();
        props.setAllowedOrigins(java.util.List.of("http://localhost"));
        assertThatThrownBy(guard::afterPropertiesSet).hasMessageContaining("HTTPS");
    }

    private LxBffProperties validProductionProperties() {
        LxBffProperties properties = new LxBffProperties();
        properties.getAuth().setClientSecret(java.util.UUID.randomUUID().toString());
        properties.getAuth().setInternalToken(java.util.UUID.randomUUID().toString());
        properties.getAuth().setRedirectUri("https://app.example.org/bff/callback");
        properties.getAuth().setIssuer("https://auth.example.org");
        properties.getAuth().setJwksUri("https://auth.example.org/oauth2/jwks");
        properties.setAllowedOrigins(java.util.List.of("https://app.example.org"));
        properties.setCookieSecure(true);
        properties.setSessionCookieName("__Host-lx_session");
        return properties;
    }
}
