package com.lucidx.gateway.auth;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class GatewayProductionConfigurationValidatorTest {
    @Test
    void rejectsMissingJwtSettingsInternalTokenOrMarker() {
        var env = new MockEnvironment();
        var settings = new LxGatewayAuthProperties();
        var guard = new GatewayProductionConfigurationValidator(settings, env);
        guard.afterPropertiesSet();
        env.setActiveProfiles("cloud");
        assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet);
        env.setProperty("lucidx.smoke.marker", "lucidx-gateway.yaml@LUCIDX");
        assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet);
        env.setProperty("lucidx.gateway-auth.internal-token", UUID.randomUUID().toString());
        assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet);
        settings.setJwksUri("https://auth.example.org/oauth2/jwks");
        settings.setIssuer("https://auth.example.org");
        guard.afterPropertiesSet();
        settings.setPublicPaths(java.util.List.of("/**"));
        assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet);
    }
}
