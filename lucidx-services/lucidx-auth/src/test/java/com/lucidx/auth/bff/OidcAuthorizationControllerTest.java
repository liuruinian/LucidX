package com.lucidx.auth.bff;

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

import java.net.URI;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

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
        upstream = mock(OidcProviderClient.class);
        accounts = mock(LxCredentialAuthenticator.class);
        authorization = mock(LxBffAuthorizationController.class);
        controller = new OidcAuthorizationController(upstream, accounts, authorization);
        provider = new OidcProperties.Provider(URI.create(ISSUER), URI.create("https://idp.example.com/authorize"),
            URI.create("https://idp.example.com/token"), URI.create("https://idp.example.com/jwks"),
            URI.create("https://app.example.com/bff/auth/oidc/callback/acme"), "client-id", "client-secret");
    }

    @Test
    @DisplayName("start 返回根客户端生成的上游授权地址")
    void startShouldReturnAuthorizationUrl() {
        when(upstream.authorizationUrl(TENANT, "state-1", "nonce-1", "challenge-1"))
            .thenReturn("https://idp.example.com/authorize?state=state-1");

        R<String> response = controller.start(new OidcAuthorizationController.Start(
            TENANT, "state-1", "nonce-1", "challenge-1"));

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.data()).isEqualTo("https://idp.example.com/authorize?state=state-1");
    }

    @Test
    @DisplayName("start 拒绝缺失请求或租户编码")
    void startShouldRejectInvalidRequest() {
        assertThatThrownBy(() -> controller.start(null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> controller.start(new OidcAuthorizationController.Start(" ", "s", "n", "c")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("租户编码");
        verify(upstream, never()).authorizationUrl(any(), any(), any(), any());
    }

    @Test
    @DisplayName("callback 先校验上游 ID Token 换取 subject，再映射本地用户并签发授权码")
    void callbackShouldVerifyUpstreamThenIssueLocalCode() {
        var local = local(TENANT);
        when(upstream.subject(TENANT, "up-code", "verifier-1", "nonce-1")).thenReturn("sub-1");
        when(upstream.provider(TENANT)).thenReturn(provider);
        when(accounts.authenticateOidc(TENANT, ISSUER, "sub-1")).thenReturn(credential());
        when(authorization.authorize(eq(local), any())).thenAnswer(invocation -> {
            Supplier<LxCredentialAuthenticator.AuthenticatedCredential> supplier = invocation.getArgument(1);
            supplier.get();
            return R.ok(new LxBffAuthorizationController.AuthorizationCodeResponse(
                "local-code", "http://localhost:3001/bff/callback", "alice"));
        });

        R<LxBffAuthorizationController.AuthorizationCodeResponse> response = controller.callback(
            new OidcAuthorizationController.Callback(local, "up-code", "verifier-1", "nonce-1"));

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.data().code()).isEqualTo("local-code");
        verify(accounts).authenticateOidc(TENANT, ISSUER, "sub-1");
    }

    @Test
    @DisplayName("callback 拒绝缺失本地授权请求或租户编码")
    void callbackShouldRejectInvalidRequest() {
        assertThatThrownBy(() -> controller.callback(null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("回调参数无效");
        assertThatThrownBy(() -> controller.callback(
            new OidcAuthorizationController.Callback(null, "c", "v", "n")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("回调参数无效");
        assertThatThrownBy(() -> controller.callback(
            new OidcAuthorizationController.Callback(local(" "), "c", "v", "n")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("回调参数无效");
        verify(authorization, never()).authorize(any(), any());
    }

    @Test
    @DisplayName("callback 向上传播未绑定身份与上游故障，由统一异常处理映射")
    void callbackShouldPropagateFailures() {
        var local = local(TENANT);
        OAuth2AuthenticationException unbound = new OAuth2AuthenticationException(
            new OAuth2Error(OAuth2ErrorCodes.INVALID_GRANT, "x", null));
        when(authorization.authorize(eq(local), any())).thenAnswer(invocation -> {
            Supplier<LxCredentialAuthenticator.AuthenticatedCredential> supplier = invocation.getArgument(1);
            supplier.get();
            return R.ok(null);
        });
        when(upstream.provider(TENANT)).thenReturn(provider);
        org.mockito.Mockito.doThrow(new OidcProviderClient.UpstreamUnavailable("企业身份服务暂不可用", null))
            .when(upstream).subject(TENANT, "up-code", "verifier-1", "nonce-1");
        assertThatThrownBy(() -> controller.callback(
            new OidcAuthorizationController.Callback(local, "up-code", "verifier-1", "nonce-1")))
            .isInstanceOf(OidcProviderClient.UpstreamUnavailable.class);

        org.mockito.Mockito.doThrow(new IllegalArgumentException("企业身份令牌无效"))
            .when(upstream).subject(TENANT, "up-code", "verifier-1", "nonce-1");
        assertThatThrownBy(() -> controller.callback(
            new OidcAuthorizationController.Callback(local, "up-code", "verifier-1", "nonce-1")))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("令牌无效");

        org.mockito.Mockito.doReturn("sub-1")
            .when(upstream).subject(TENANT, "up-code", "verifier-1", "nonce-1");
        when(accounts.authenticateOidc(TENANT, ISSUER, "sub-1")).thenThrow(unbound);
        assertThatThrownBy(() -> controller.callback(
            new OidcAuthorizationController.Callback(local, "up-code", "verifier-1", "nonce-1")))
            .isInstanceOf(OAuth2AuthenticationException.class);
    }

    @Test
    @DisplayName("异常映射：未绑定 401 通用文案、上游故障 503、参数错误 400")
    void exceptionHandlersShouldMapStatusSafely() {
        ResponseEntity<R<Void>> unbound = controller.handleAuthenticationError(new OAuth2AuthenticationException(
            new OAuth2Error(OAuth2ErrorCodes.INVALID_GRANT, "内部敏感细节", null)));
        assertThat(unbound.getStatusCode().value()).isEqualTo(401);
        assertThat(unbound.getBody().code()).isEqualTo(ErrorCode.UNAUTHORIZED.getCode());
        assertThat(unbound.getBody().msg()).isEqualTo("企业身份未绑定或用户不可用")
            .doesNotContain("内部敏感细节");

        ResponseEntity<R<Void>> server = controller.handleAuthenticationError(new OAuth2AuthenticationException(
            new OAuth2Error(OAuth2ErrorCodes.SERVER_ERROR, "内部细节", null)));
        assertThat(server.getStatusCode().value()).isEqualTo(503);
        assertThat(server.getBody().code()).isEqualTo(ErrorCode.REMOTE_CALL_FAILED.getCode());
        assertThat(server.getBody().msg()).doesNotContain("内部细节");

        ResponseEntity<R<Void>> upstream = controller.handleUpstreamUnavailable(
            new OidcProviderClient.UpstreamUnavailable("内部地址", null));
        assertThat(upstream.getStatusCode().value()).isEqualTo(503);
        assertThat(upstream.getBody().code()).isEqualTo(ErrorCode.REMOTE_CALL_FAILED.getCode());
        assertThat(upstream.getBody().msg()).doesNotContain("内部地址");

        ResponseEntity<R<Void>> bad = controller.handleBadRequest(
            new IllegalArgumentException("企业身份令牌无效"));
        assertThat(bad.getStatusCode().value()).isEqualTo(400);
        assertThat(bad.getBody().code()).isEqualTo(ErrorCode.PARAM_INVALID.getCode());
        assertThat(bad.getBody().msg()).isEqualTo("企业身份令牌无效");

        ResponseEntity<R<Void>> fallback = controller.handleBadRequest(new IllegalArgumentException());
        assertThat(fallback.getBody().msg()).isEqualTo("企业登录请求无效");
    }
}
