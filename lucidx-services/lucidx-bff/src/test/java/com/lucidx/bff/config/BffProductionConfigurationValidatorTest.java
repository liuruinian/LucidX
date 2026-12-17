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

        assertThatCode(() -> new BffProductionConfigurationValidator(properties, environment).run(null))
                .doesNotThrowAnyException();
    }

    @Test
    void productionRejectsDefaultClientSecret() {
        LxBffProperties properties = new LxBffProperties();
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThatThrownBy(() -> new BffProductionConfigurationValidator(properties, environment).run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("客户端密钥");
    }

    @Test
    void productionRejectsInsecureCookie() {
        LxBffProperties properties = validProductionProperties();
        properties.setCookieSecure(false);
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThatThrownBy(() -> new BffProductionConfigurationValidator(properties, environment).run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Secure");
    }

    @Test
    void productionAcceptsExplicitSecureConfiguration() {
        LxBffProperties properties = validProductionProperties();
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThatCode(() -> new BffProductionConfigurationValidator(properties, environment).run(null))
                .doesNotThrowAnyException();
    }

    private LxBffProperties validProductionProperties() {
        LxBffProperties properties = new LxBffProperties();
        properties.getAuth().setClientSecret("production-secret");
        properties.getAuth().setInternalToken("production-internal-token");
        properties.setCookieSecure(true);
        properties.setSessionCookieName("__Host-lx_session");
        return properties;
    }
}
