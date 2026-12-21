package com.lucidx.auth.config;

import java.util.List;
import java.util.Map;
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
		this.env.setActiveProfiles("cloud");
		this.env.setProperty("lucidx.smoke.marker", "lucidx-auth.yaml@LUCIDX");
		this.env.setProperty("lucidx.audit.durability-confirmed", "true");
		this.config.setInternalToken(UUID.randomUUID().toString());
		this.config.setIssuer("https://auth.example.org");
		this.config.setJwkFile("/run/secrets/auth.json");
		this.bff.setClientId("lucidx-bff");
		this.bff.setClientSecret(UUID.randomUUID().toString());
		this.bff.setGrantTypes(List.of("authorization_code", "refresh_token"));
		this.bff.setRedirectUris(List.of("https://app.example.org/bff/callback"));
		this.config.setClients(Map.of("bff", this.bff));
	}

	private void validate() {
		new AuthProductionConfigurationValidator(this.config, this.env).afterPropertiesSet();
	}

	@Test
	void productionRequiresJwkAndHttpsWithNoQueryOnIssuer() {
		validate();
		for (String bad : new String[]{"http://example.org", "https://example.org?q=x"}) {
			this.config.setIssuer(bad);
			assertThatIllegalStateException().isThrownBy(this::validate);
		}
		this.config.setIssuer("https://auth.example.org");
		this.config.setJwkFile("");
		assertThatIllegalStateException().isThrownBy(this::validate).withMessageContaining("JWK");
		this.env.setActiveProfiles("dev");
		validate();
	}

	@Test
	void productionRejectsImplicitPasswordGrantAndWeakClients() {
		this.bff.setGrantTypes(List.of(" Password "));
		assertThatIllegalStateException().isThrownBy(this::validate).withMessageContaining("password");
		this.config.setPasswordGrantEnabled(true);
		validate();
		this.bff.setClientSecret("local-only");
		assertThatIllegalStateException().isThrownBy(this::validate);
		this.config.setClients(Map.of());
		assertThatIllegalStateException().isThrownBy(this::validate);
	}

	@Test
	void productionRequiresExplicitClientSettingsInternalTokenAndMatchingMarker() {
		this.bff.setPostLogoutRedirectUris(List.of("http://localhost"));
		assertThatIllegalStateException().isThrownBy(this::validate);
		this.bff.setPostLogoutRedirectUris(List.of());
		this.bff.setRedirectUris(List.of("http://localhost/callback"));
		assertThatIllegalStateException().isThrownBy(this::validate);
		this.bff.setRedirectUris(List.of());
		assertThatIllegalStateException().isThrownBy(this::validate);
		this.bff.setRedirectUris(List.of("https://example.org/callback"));
		this.bff.setRequireProofKey(false);
		assertThatIllegalStateException().isThrownBy(this::validate);
		this.bff.setRequireProofKey(true);
		this.env.setProperty("lucidx.smoke.marker", "lucidx-bff.yaml@LUCIDX");
		assertThatIllegalStateException().isThrownBy(this::validate);
		this.env.setProperty("lucidx.smoke.marker", "lucidx-auth.yaml@LUCIDX");
		this.config.setInternalToken("");
		assertThatIllegalStateException().isThrownBy(this::validate);
	}
}
