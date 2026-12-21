package com.lucidx.common.core.config;

import java.util.Base64;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

class ProductionSettingsTest {
	@Test
	void cloudIsAlsoAProductionProfileEvenWithAnotherActiveProfile() {
		for (String name : new String[]{"prod", "PRODUCTION", "cloud"}) {
			assertThat(ProductionSettings.production("dev", name)).isTrue();
		}
		assertThat(ProductionSettings.production("local", "test")).isFalse();
		assertThat(ProductionSettings.production(new String[0], new String[]{"prod"})).isTrue();
		assertThat(ProductionSettings.production(new String[]{"test"}, new String[]{"prod"})).isFalse();
	}

	@Test
	void serviceAndGroupMustMatchARealMarker() {
		assertThatCode(() -> ProductionSettings.marker("lucidx-bff", "ABC", "lucidx-bff.yaml@ABC"))
			.doesNotThrowAnyException();
		for (String marker : new String[]{null, "", "lucidx-auth.yaml@ABC", "lucidx-bff.yaml@X"}) {
			assertThatIllegalStateException().isThrownBy(() -> ProductionSettings.marker("lucidx-bff", "ABC", marker));
		}
		assertThatIllegalStateException().isThrownBy(() ->
			ProductionSettings.marker("lucidx-auth", " ", "lucidx-auth.yaml@ "));
	}

	@Test
	void secretsAreNeverEchoedAndMustBeExplicit() {
		for (String secret : new String[]{"", "unconfigured", "a".repeat(32), "${INTERNAL_API_TOKEN:missing-value}",
			"CHANGE-ME-" + UUID.randomUUID(), "{noop}" + UUID.randomUUID(), UUID.randomUUID() + "\n"}) {
			Throwable problem = catchThrowable(() -> ProductionSettings.secret("client", secret));
			assertThat(problem).isInstanceOf(IllegalStateException.class).hasMessageContaining("client");
			if (!secret.isBlank()) {
				assertThat(problem.getMessage()).doesNotContain(secret);
			}
		}
		assertThatCode(() -> ProductionSettings.secret("client", UUID.randomUUID().toString()))
			.doesNotThrowAnyException();
		assertThatIllegalStateException().isThrownBy(() -> ProductionSettings.secret("client", null));
	}

	@Test
	void masterKeyMustDecodeToExactly32RandomBytes() {
		byte[] key = new byte[32];
		new java.security.SecureRandom().nextBytes(key);
		ProductionSettings.masterKey(Base64.getEncoder().encodeToString(key));
		for (String bad : new String[]{null, "not-base64", Base64.getEncoder().encodeToString(new byte[32]),
			Base64.getEncoder().encodeToString(new byte[31])}) {
			assertThatIllegalStateException().isThrownBy(() -> ProductionSettings.masterKey(bad));
		}
	}

	@Test
	void invalidEndpointKeepsSyntaxDiagnosticsButNoRawInput() {
		assertThatThrownBy(() -> ProductionSettings.https("endpoint", "https://private-detail bad/"))
			.isInstanceOf(IllegalStateException.class)
			.hasCauseInstanceOf(java.net.URISyntaxException.class)
			.hasMessageNotContaining("private-detail")
			.cause().hasMessageNotContaining("private-detail");
	}

	@Test
	void requireAbsoluteHttpsWithoutFragmentOrCredentials() {
		ProductionSettings.https("url", "https://auth.example.org:8443/callback");
		for (String url : new String[]{null, "", "/foo", "http://example.org/", "https:/foo", "https://a@b.test/",
			"https://example.org#secret", "https://bad url/"}) {
			assertThatIllegalStateException().isThrownBy(() -> ProductionSettings.https("url", url));
		}
	}
}
