package com.lucidx.auth.bff;

import java.net.URI;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.auth.config.LxCredentialAuthenticator;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("OIDC BFF 内部协作端点")
class OidcAuthorizationControllerTest {

	private static final String TENANT = "acme";
	private static final String ISSUER = "https://idp.example.com";

	private OidcProviderClient upstream;
	private LxCredentialAuthenticator accounts;
	private LxBffAuthorizationController authorization;
	private OidcAuthorizationController controller;
	private OidcProperties.Provider provider;

	private static LxBffAuthorizationController.AuthorizationCodeRequest local(String tenant) {
		return new LxBffAuthorizationController.AuthorizationCodeRequest(tenant, null, null, "lucidx-bff",
			"bff-secret", "http://localhost:3001/bff/callback", "openid profile api",
			"state-1", "nonce-1", "a".repeat(43), "S256");
	}

	private static LxCredentialAuthenticator.AuthenticatedCredential credential() {
		TenantInfoDTO tenant = new TenantInfoDTO(1L, TENANT, "ACME", "ENTERPRISE", "ROW",
			null, null, "ACTIVE", OffsetDateTime.now().plusDays(1), 0L);
		UserAuthSnapshotDTO user = new UserAuthSnapshotDTO(1001L, 1L, TENANT, "alice", "爱丽丝",
			"not-used", "ACTIVE");
		PermissionSnapshotDTO snapshot = new PermissionSnapshotDTO(1001L, 1L, TENANT,
			List.of("ROLE_USER"), List.of("system:user:list"), 0L);
		return new LxCredentialAuthenticator.AuthenticatedCredential(tenant, user, snapshot,
			Map.of("tenant_id", 1L, "tenant_code", TENANT, "permissions", List.of("system:user:list")));
	}

	@BeforeEach
	void setUp() {
		this.upstream = mock(OidcProviderClient.class);
		this.accounts = mock(LxCredentialAuthenticator.class);
		this.authorization = mock(LxBffAuthorizationController.class);
		this.controller = new OidcAuthorizationController(this.upstream, this.accounts, this.authorization);
		this.provider = new OidcProperties.Provider(URI.create(ISSUER), URI.create("https://idp.example.com/authorize"),
			URI.create("https://idp.example.com/token"), URI.create("https://idp.example.com/jwks"),
			URI.create("https://app.example.com/bff/auth/oidc/callback/acme"), "client-id", "client-secret");
	}

	@Test
	@DisplayName("start 返回根客户端生成的上游授权地址")
	void startShouldReturnAuthorizationUrl() {
		when(this.upstream.authorizationUrl(TENANT, "state-1", "nonce-1", "challenge-1"))
			.thenReturn("https://idp.example.com/authorize?state=state-1");

		R<String> response = this.controller.start(new OidcAuthorizationController.Start(
			TENANT, "state-1", "nonce-1", "challenge-1"));

		assertThat(response.isSuccess()).isTrue();
		assertThat(response.data()).isEqualTo("https://idp.example.com/authorize?state=state-1");
	}

	@Test
	@DisplayName("start 拒绝缺失请求或租户编码")
	void startShouldRejectInvalidRequest() {
		assertThatThrownBy(() -> this.controller.start(null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> this.controller.start(new OidcAuthorizationController.Start(" ", "s", "n", "c")))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("租户编码");
		verify(this.upstream, never()).authorizationUrl(any(), any(), any(), any());
	}

	@Test
	@DisplayName("callback 先校验上游 ID Token 换取 subject，再映射本地用户并签发授权码")
	void callbackShouldVerifyUpstreamThenIssueLocalCode() {
		LxBffAuthorizationController.AuthorizationCodeRequest local = local(TENANT);
		when(this.upstream.subject(TENANT, "up-code", "verifier-1", "nonce-1")).thenReturn("sub-1");
		when(this.upstream.provider(TENANT)).thenReturn(this.provider);
		when(this.accounts.authenticateOidc(TENANT, ISSUER, "sub-1")).thenReturn(credential());
		when(this.authorization.authorize(eq(local), any())).thenAnswer(invocation -> {
			Supplier<LxCredentialAuthenticator.AuthenticatedCredential> supplier = invocation.getArgument(1);
			supplier.get();
			return R.ok(new LxBffAuthorizationController.AuthorizationCodeResponse(
				"local-code", "http://localhost:3001/bff/callback", "alice"));
		});

		R<LxBffAuthorizationController.AuthorizationCodeResponse> response = this.controller.callback(
			new OidcAuthorizationController.Callback(local, "up-code", "verifier-1", "nonce-1"));

		assertThat(response.isSuccess()).isTrue();
		assertThat(response.data().code()).isEqualTo("local-code");
		verify(this.accounts).authenticateOidc(TENANT, ISSUER, "sub-1");
	}

	@Test
	@DisplayName("callback 拒绝缺失本地授权请求或租户编码")
	void callbackShouldRejectInvalidRequest() {
		assertThatThrownBy(() -> this.controller.callback(null))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("回调参数无效");
		assertThatThrownBy(() -> this.controller.callback(
			new OidcAuthorizationController.Callback(null, "c", "v", "n")))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("回调参数无效");
		assertThatThrownBy(() -> this.controller.callback(
			new OidcAuthorizationController.Callback(local(" "), "c", "v", "n")))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("回调参数无效");
		verify(this.authorization, never()).authorize(any(), any());
	}

	@Test
	@DisplayName("callback 向上传播未绑定身份与上游故障，由统一异常处理映射")
	void callbackShouldPropagateFailures() {
		LxBffAuthorizationController.AuthorizationCodeRequest local = local(TENANT);
		OAuth2AuthenticationException unbound = new OAuth2AuthenticationException(
			new OAuth2Error(OAuth2ErrorCodes.INVALID_GRANT, "x", null));
		when(this.authorization.authorize(eq(local), any())).thenAnswer(invocation -> {
			Supplier<LxCredentialAuthenticator.AuthenticatedCredential> supplier = invocation.getArgument(1);
			supplier.get();
			return R.ok(null);
		});
		when(this.upstream.provider(TENANT)).thenReturn(this.provider);
		org.mockito.Mockito.doThrow(new OidcProviderClient.UpstreamUnavailable("企业身份服务暂不可用", null))
			.when(this.upstream).subject(TENANT, "up-code", "verifier-1", "nonce-1");
		assertThatThrownBy(() -> this.controller.callback(
			new OidcAuthorizationController.Callback(local, "up-code", "verifier-1", "nonce-1")))
			.isInstanceOf(OidcProviderClient.UpstreamUnavailable.class);

		org.mockito.Mockito.doThrow(new IllegalArgumentException("企业身份令牌无效"))
			.when(this.upstream).subject(TENANT, "up-code", "verifier-1", "nonce-1");
		assertThatThrownBy(() -> this.controller.callback(
			new OidcAuthorizationController.Callback(local, "up-code", "verifier-1", "nonce-1")))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessageContaining("令牌无效");

		org.mockito.Mockito.doReturn("sub-1")
			.when(this.upstream).subject(TENANT, "up-code", "verifier-1", "nonce-1");
		when(this.accounts.authenticateOidc(TENANT, ISSUER, "sub-1")).thenThrow(unbound);
		assertThatThrownBy(() -> this.controller.callback(
			new OidcAuthorizationController.Callback(local, "up-code", "verifier-1", "nonce-1")))
			.isInstanceOf(OAuth2AuthenticationException.class);
	}

	@Test
	@DisplayName("异常映射：未绑定 401 通用文案、上游故障 503、参数错误 400")
	void exceptionHandlersShouldMapStatusSafely() {
		ResponseEntity<R<Void>> unbound = this.controller.handleAuthenticationError(new OAuth2AuthenticationException(
			new OAuth2Error(OAuth2ErrorCodes.INVALID_GRANT, "内部敏感细节", null)));
		assertThat(unbound.getStatusCode().value()).isEqualTo(401);
		assertThat(unbound.getBody().code()).isEqualTo(ErrorCode.UNAUTHORIZED.getCode());
		assertThat(unbound.getBody().msg()).isEqualTo("企业身份未绑定或用户不可用")
			.doesNotContain("内部敏感细节");

		ResponseEntity<R<Void>> server = this.controller.handleAuthenticationError(new OAuth2AuthenticationException(
			new OAuth2Error(OAuth2ErrorCodes.SERVER_ERROR, "内部细节", null)));
		assertThat(server.getStatusCode().value()).isEqualTo(503);
		assertThat(server.getBody().code()).isEqualTo(ErrorCode.REMOTE_CALL_FAILED.getCode());
		assertThat(server.getBody().msg()).doesNotContain("内部细节");

		ResponseEntity<R<Void>> upstream = this.controller.handleUpstreamUnavailable(
			new OidcProviderClient.UpstreamUnavailable("内部地址", null));
		assertThat(upstream.getStatusCode().value()).isEqualTo(503);
		assertThat(upstream.getBody().code()).isEqualTo(ErrorCode.REMOTE_CALL_FAILED.getCode());
		assertThat(upstream.getBody().msg()).doesNotContain("内部地址");

		ResponseEntity<R<Void>> bad = this.controller.handleBadRequest(
			new IllegalArgumentException("企业身份令牌无效"));
		assertThat(bad.getStatusCode().value()).isEqualTo(400);
		assertThat(bad.getBody().code()).isEqualTo(ErrorCode.PARAM_INVALID.getCode());
		assertThat(bad.getBody().msg()).isEqualTo("企业身份令牌无效");

		ResponseEntity<R<Void>> fallback = this.controller.handleBadRequest(new IllegalArgumentException());
		assertThat(fallback.getBody().msg()).isEqualTo("企业登录请求无效");
	}

	@Test
	void callbackDoesNotExposeProtocolValuesOrProviderDiagnostics() {
		String marker = java.util.UUID.randomUUID().toString();
		OidcAuthorizationController.Start start = new OidcAuthorizationController.Start(marker, marker, marker, marker);
		OidcAuthorizationController.Callback callback =
			new OidcAuthorizationController.Callback(null, marker, marker, marker);
		assertThat(start.toString()).doesNotContain(marker);
		assertThat(callback.toString()).doesNotContain(marker);
		assertThat(this.controller.handleBadRequest(new IllegalArgumentException(marker)).getBody().msg())
			.isEqualTo("企业登录请求无效");
	}
}
