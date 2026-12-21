package com.lucidx.auth.config;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class AuthProductionConfigurationValidatorTest {
    private final MockEnvironment env = new MockEnvironment();
    private final LxAuthProperties config = new LxAuthProperties();
    private final LxAuthProperties.Client bff = new LxAuthProperties.Client();

    @BeforeEach
    void setup() {
        env.setActiveProfiles("cloud");
        env.setProperty("lucidx.smoke.marker", "lucidx-auth.yaml@LUCIDX");
        env.setProperty("lucidx.audit.durability-confirmed", "true");
        config.setInternalToken(UUID.randomUUID().toString());
        config.setIssuer("https://auth.example.org");
        config.setJwkFile("/run/secrets/auth.json");
        bff.setClientId("lucidx-bff");
        bff.setClientSecret(UUID.randomUUID().toString());
        bff.setGrantTypes(List.of("authorization_code", "refresh_token"));
        bff.setRedirectUris(List.of("https://app.example.org/bff/callback"));
        config.getClients().put("bff", bff);
    }

    private void validate() {
        new AuthProductionConfigurationValidator(config, env).afterPropertiesSet();
    }

    @Test
    void productionRequiresJwkAndHttpsWithNoQueryOnIssuer() {
        validate();
        for (String bad : new String[]{"http://example.org", "https://example.org?q=x"}) {
            config.setIssuer(bad);
            assertThatIllegalStateException().isThrownBy(this::validate);
        }
        config.setIssuer("https://auth.example.org");
        config.setJwkFile("");
        assertThatIllegalStateException().isThrownBy(this::validate).withMessageContaining("JWK");
        env.setActiveProfiles("dev");
        validate();
    }

    @Test
    void productionRejectsImplicitPasswordGrantAndWeakClients() {
        bff.setGrantTypes(List.of(" Password "));
        assertThatIllegalStateException().isThrownBy(this::validate).withMessageContaining("password");
        config.setPasswordGrantEnabled(true);
        validate();
        bff.setClientSecret("local-only");
        assertThatIllegalStateException().isThrownBy(this::validate);
        config.getClients().clear();
        assertThatIllegalStateException().isThrownBy(this::validate);
    }

    @Test
    void productionRequiresExplicitClientSettingsInternalTokenAndMatchingMarker() {
        bff.setPostLogoutRedirectUris(List.of("http://localhost"));
        assertThatIllegalStateException().isThrownBy(this::validate);
        bff.setPostLogoutRedirectUris(List.of());
        bff.setRedirectUris(List.of("http://localhost/callback"));
        assertThatIllegalStateException().isThrownBy(this::validate);
        bff.setRedirectUris(List.of());
        assertThatIllegalStateException().isThrownBy(this::validate);
        bff.setRedirectUris(List.of("https://example.org/callback"));
        bff.setRequireProofKey(false);
        assertThatIllegalStateException().isThrownBy(this::validate);
        bff.setRequireProofKey(true);
        env.setProperty("lucidx.smoke.marker", "lucidx-bff.yaml@LUCIDX");
        assertThatIllegalStateException().isThrownBy(this::validate);
        env.setProperty("lucidx.smoke.marker", "lucidx-auth.yaml@LUCIDX");
        config.setInternalToken("");
        assertThatIllegalStateException().isThrownBy(this::validate);
    }
}
