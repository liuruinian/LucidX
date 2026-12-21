package com.lucidx.auth.config;

import java.util.Map;

import com.lucidx.auth.password.LxPasswordGrantAuthenticationToken;
import org.junit.jupiter.api.Test;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LxJwtClaimsCustomizerTest {

	private final LxJwtClaimsCustomizer customizer = new LxJwtClaimsCustomizer();

	private final JwtEncodingContext context = mock(JwtEncodingContext.class);

	private final JwtClaimsSet.Builder claims = JwtClaimsSet.builder().subject("principal");

	@Test
	void unchangedWhenNoBusinessClaimsOrWhenIssuingARefreshToken() {
		when(this.context.getTokenType()).thenReturn(OAuth2TokenType.ACCESS_TOKEN);
		when(this.context.getClaims()).thenReturn(this.claims);

		this.customizer.customize(this.context);
		fromAuthorization(Map.of("tenant_id", 123L));
		when(this.context.getTokenType()).thenReturn(OAuth2TokenType.REFRESH_TOKEN);
		this.customizer.customize(this.context);

		assertThat(this.claims.build().getClaims()).containsOnlyKeys("sub");
	}

	@Test
	void accessTokensUseAuthorizationClaimsUnlessGrantHasCurrentValues() {
		fromAuthorization(Map.of("tenant_id", 123L));
		this.customizer.customize(this.context);
		assertThat(this.claims.build().getClaims()).containsEntry("tenant_id", 123L);

		LxPasswordGrantAuthenticationToken grant = new LxPasswordGrantAuthenticationToken(mock(Authentication.class),
			Map.of(LxPasswordGrantAuthenticationToken.PARAM_CLAIMS, Map.of("tenant_id", 456L)));
		when(this.context.getAuthorizationGrant()).thenReturn(grant);
		this.customizer.customize(this.context);

		assertThat(this.claims.build().getClaims()).containsEntry("tenant_id", 456L);
	}

	@Test
	void malformedClaimKeysAreRejectedWithoutLeakingValues() {
		fromAuthorization(Map.of(27L, "private-detail"));

		assertThatThrownBy(() -> this.customizer.customize(this.context))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageNotContaining("private-detail");
	}

	private void fromAuthorization(Map<?, ?> values) {
		OAuth2Authorization authorization = mock(OAuth2Authorization.class);
		when(authorization.getAttribute(LxPasswordGrantAuthenticationToken.PARAM_CLAIMS))
			.thenReturn(values);
		when(this.context.getAuthorization()).thenReturn(authorization);
		when(this.context.getTokenType()).thenReturn(OAuth2TokenType.ACCESS_TOKEN);
		when(this.context.getClaims()).thenReturn(this.claims);
	}
}
