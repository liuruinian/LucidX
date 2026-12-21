package com.lucidx.system.infrastructure.config;

import java.util.Base64;
import java.util.UUID;

import com.lucidx.system.config.ApiKeyProperties;
import com.lucidx.system.infrastructure.security.InternalApiProperties;
import org.junit.jupiter.api.Test;

import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class SystemProductionConfigurationValidatorTest {
	@Test
	void guardRequiresServiceMarkerInternalAuthorizationAndBothApiKeySecrets() {
		MockEnvironment env = new MockEnvironment();
		InternalApiProperties internal = new InternalApiProperties();
		ApiKeyProperties keys = new ApiKeyProperties();
		SystemProductionConfigurationValidator guard = new SystemProductionConfigurationValidator(internal, keys, env);
		guard.afterPropertiesSet();
		env.setActiveProfiles("production");
		assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet);
		env.setProperty("lucidx.smoke.marker", "lucidx-system.yaml@LUCIDX");
		assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet);
		internal.setToken(UUID.randomUUID().toString());
		assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet);
		keys.setApisixAdminKey(UUID.randomUUID().toString());
		assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet);
		byte[] bytes = new byte[32];
		new java.security.SecureRandom().nextBytes(bytes);
		keys.setMasterKey(Base64.getEncoder().encodeToString(bytes));
		env.setProperty("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
			"https://auth.example.org/oauth2/jwks");
		env.setProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri", "https://auth.example.org");
		assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet)
			.withMessageContaining("APISIX_ADMIN_URL");
		keys.setApisixAdminUrl("https://apisix-admin.test:9180");
		assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet)
			.withMessageContaining("APISIX_GATEWAY_URL");
		keys.setApisixGatewayUrl("https://apisix.test");
		guard.afterPropertiesSet();
		internal.setEnabled(false);
		assertThatIllegalStateException().isThrownBy(guard::afterPropertiesSet);
	}
}
