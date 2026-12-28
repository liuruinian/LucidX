package com.lucidx.auth.redis;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("授权记录 Jackson 2 兼容边界")
class AuthorizationCodecTest {

	private final RegisteredClient client = RegisteredClient.withId("client-1")
		.clientId("lucidx-web")
		.clientSecret("{noop}secret")
		.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
		.authorizationGrantType(new AuthorizationGrantType("password"))
		.authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
		.scope("api")
		.build();

	private final AuthorizationCodec codec = new AuthorizationCodec(
		new InMemoryRegisteredClientRepository(this.client));

	@Test
	@DisplayName("未知令牌类型必须拒绝，不能退化为不受控反序列化")
	void decodeWhenTokenKindUnknownRejectsRecord() {
		String encoded = encodedAuthorization();

		assertThatThrownBy(() -> this.codec.decode(
			encoded.replace("\"kind\":\"access_token\"", "\"kind\":\"unknown\"")))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("不支持的授权令牌类型");
	}

	@Test
	@DisplayName("缺少令牌失效标记必须拒绝，避免旧记录被误用")
	void decodeWhenInvalidationMetadataMissingRejectsRecord() {
		String encoded = encodedAuthorization();
		String marker = "\"" + OAuth2Authorization.Token.INVALIDATED_METADATA_NAME + "\":false";

		assertThatThrownBy(() -> this.codec.decode(encoded.replace(marker, "\"unrelated\":false")))
			.isInstanceOf(IllegalStateException.class)
			.hasMessageContaining("授权记录缺少令牌失效标记");
	}

	@Test
	@DisplayName("OIDC 声明中的 Instant 与 Date 在旧格式往返后保持原类型")
	void roundTripWhenOidcClaimsContainInstantAndDatePreservesTypes() {
		Instant issued = Instant.parse("2026-12-28T10:00:00Z");
		Date authTime = Date.from(issued.minusSeconds(30));
		Map<String, Object> claims = new LinkedHashMap<>();
		claims.put("sub", "1001");
		claims.put("auth_time", authTime);
		claims.put("nbf", issued);
		OidcIdToken token = new OidcIdToken("id-" + UUID.randomUUID(), issued,
			issued.plus(Duration.ofHours(1)), claims);
		OAuth2Authorization authorization = OAuth2Authorization.withRegisteredClient(this.client)
			.id(UUID.randomUUID().toString())
			.principalName("1001")
			.authorizationGrantType(new AuthorizationGrantType("password"))
			.authorizedScopes(Set.of("api"))
			.token(token)
			.build();

		OAuth2Authorization restored = this.codec.decode(
			this.codec.encode(authorization, List.of(authorization.getToken(OidcIdToken.class))));

		assertThat(restored).isNotNull();
		Map<String, Object> restoredClaims = restored.getToken(OidcIdToken.class).getClaims();
		assertThat(restoredClaims.get("auth_time")).isInstanceOf(Date.class).isEqualTo(authTime);
		assertThat(restoredClaims.get("nbf")).isInstanceOf(Instant.class).isEqualTo(issued);
	}

	private String encodedAuthorization() {
		Instant issued = Instant.parse("2026-12-28T10:00:00Z");
		OAuth2AccessToken token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
			"access-" + UUID.randomUUID(), issued, issued.plus(Duration.ofHours(1)), Set.of("api"));
		OAuth2Authorization authorization = OAuth2Authorization.withRegisteredClient(this.client)
			.id(UUID.randomUUID().toString())
			.principalName("1001")
			.authorizationGrantType(new AuthorizationGrantType("password"))
			.authorizedScopes(Set.of("api"))
			.accessToken(token)
			.build();
		return this.codec.encode(authorization, List.of(authorization.getAccessToken()));
	}
}
