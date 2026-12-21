package com.lucidx.auth.bff;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.auth.config.LxAuthorizationServerConfiguration;
import com.lucidx.auth.config.LxCredentialAuthenticator;
import com.lucidx.common.core.R;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.server.authorization.InMemoryOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("BFF 授权码登录适配")
class LxBffAuthorizationControllerTest {

	private LxAuthorizationServerConfiguration configuration;
	private PasswordEncoder passwordEncoder;
	private OAuth2AuthorizationService authorizationService;
	private LxCredentialAuthenticator authenticator;
	private LxBffAuthorizationController controller;

	@BeforeEach
	void setUp() {
		this.configuration = new LxAuthorizationServerConfiguration();
		this.passwordEncoder = this.configuration.passwordEncoder();
		this.authorizationService = new InMemoryOAuth2AuthorizationService();
		this.authenticator = mock(LxCredentialAuthenticator.class);
		RegisteredClient client = RegisteredClient.withId("bff-client-1")
			.clientId("lucidx-bff")
			.clientSecret(this.passwordEncoder.encode("bff-secret"))
			.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
			.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
			.authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
			.redirectUri("http://localhost:3001/bff/callback")
			.scope("openid")
			.scope("profile")
			.scope("api")
			.clientSettings(ClientSettings.builder().requireProofKey(true).build())
			.build();
		this.controller = new LxBffAuthorizationController(
			new InMemoryRegisteredClientRepository(client), this.passwordEncoder, this.authenticator,
					this.authorizationService);

		TenantInfoDTO tenant = new TenantInfoDTO(1L, "platform", "平台租户", "PLATFORM", "ROW",
			null, null, "ACTIVE", OffsetDateTime.now().plusDays(1), 0L);
		UserAuthSnapshotDTO user = new UserAuthSnapshotDTO(1001L, 1L, "platform", "admin", "管理员",
			this.passwordEncoder.encode("Passw0rd!"), "ACTIVE");
		PermissionSnapshotDTO snapshot = new PermissionSnapshotDTO(1001L, 1L, "platform",
			List.of("ROLE_ADMIN"), List.of("*"), 0L);
		when(this.authenticator.authenticate(anyString(), anyString(), anyString()))
			.thenReturn(new LxCredentialAuthenticator.AuthenticatedCredential(tenant, user, snapshot,
				Map.of("tenant_id", 1L, "tenant_code", "platform", "permissions", List.of("*"))));
	}

	@Test
	@DisplayName("签发一次性授权码，并保存 PKCE/state/nonce/claims")
	void shouldIssueAuthorizationCodeWithPkce() {
		String challenge = "a".repeat(43);
		R<LxBffAuthorizationController.AuthorizationCodeResponse> response = this.controller
				.authorize(request(challenge));

		assertThat(response.isSuccess()).isTrue();
		assertThat(response.data().code()).hasSize(43);
		OAuth2Authorization authorization = this.authorizationService.findByToken(
			response.data().code(), new OAuth2TokenType("code"));
		assertThat(authorization).isNotNull();
		assertThat((Object) authorization.getAttribute("code_challenge")).isEqualTo(challenge);
		assertThat((Object) authorization.getAttribute("code_challenge_method")).isEqualTo("S256");
		assertThat((Object) authorization.getAttribute("state")).isEqualTo("state-1");
		assertThat((Object) authorization.getAttribute("nonce")).isEqualTo("nonce-1");
		assertThat((Object) authorization.getAttribute("lx_claims")).isInstanceOf(Map.class);
		OAuth2AuthorizationRequest authorizationRequest = authorization.getAttribute(
			OAuth2AuthorizationRequest.class.getName());
		assertThat(authorizationRequest.getRedirectUri()).isEqualTo("http://localhost:3001/bff/callback");
		assertThat(authorizationRequest.getAdditionalParameters()).containsEntry("code_challenge", challenge)
			.containsEntry("code_challenge_method", "S256");
	}

	@Test
	@DisplayName("客户端密钥错误或非 S256 PKCE 被拒绝")
	void shouldRejectBadClientOrPkce() {
		assertThatThrownBy(() -> this.controller.authorize(request("a".repeat(43), "wrong")))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("客户端认证失败");
		assertThatThrownBy(() -> this.controller.authorize(request("short")))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("S256");
	}

	@Test
	@DisplayName("凭证错误映射为 401 通用文案")
	void shouldMapCredentialFailureToGenericUnauthorized() {
		when(this.authenticator.authenticate(anyString(), anyString(), anyString()))
			.thenThrow(new OAuth2AuthenticationException(new OAuth2Error(
				OAuth2ErrorCodes.INVALID_GRANT, "租户编码、用户名或密码不正确", null)));

		assertThatThrownBy(() -> this.controller.authorize(request("a".repeat(43))))
			.isInstanceOf(OAuth2AuthenticationException.class);
		ResponseEntity<R<Void>> response = this.controller.handleAuthenticationError(new OAuth2AuthenticationException(
			new OAuth2Error(OAuth2ErrorCodes.INVALID_GRANT, "内部细节", null)));
		assertThat(response.getStatusCode().value()).isEqualTo(401);
		assertThat(response.getBody().msg()).doesNotContain("内部细节");
	}

	@Test
	void authorizationDoesNotExposePrivateCredentialsOrExceptionText() {
		String marker = java.util.UUID.randomUUID().toString();
		LxBffAuthorizationController.AuthorizationCodeRequest input = request(marker, marker);
		LxBffAuthorizationController.AuthorizationCodeResponse result =
			new LxBffAuthorizationController.AuthorizationCodeResponse(marker, marker, marker);
		assertThat(input.toString()).doesNotContain(marker, input.password(), input.username());
		assertThat(result.toString()).doesNotContain(marker);

		ResponseEntity<R<Void>> response = this.controller.handleBadRequest(new IllegalArgumentException(marker));
		assertThat(response.getStatusCode().value()).isEqualTo(400);
		assertThat(response.getBody().msg()).doesNotContain(marker);
	}

	private LxBffAuthorizationController.AuthorizationCodeRequest request(String challenge) {
		return request(challenge, "bff-secret");
	}

	private LxBffAuthorizationController.AuthorizationCodeRequest request(String challenge, String secret) {
		return new LxBffAuthorizationController.AuthorizationCodeRequest(
			"platform", "admin", "Passw0rd!", "lucidx-bff", secret,
			"http://localhost:3001/bff/callback", "openid profile api",
			"state-1", "nonce-1", challenge, "S256");
	}

	@Test
	void authenticateReturnsReadOnlyClaimsAndHidesTheUserSnapshot() {
		LxCredentialAuthenticator.AuthenticatedCredential credential =
			this.authenticator.authenticate("platform", "admin", java.util.UUID.randomUUID().toString());

		assertThat(credential.toString()).doesNotContain("platform", "admin", "permissions");
		assertThatThrownBy(credential.claims()::clear).isInstanceOf(UnsupportedOperationException.class);
	}
}
