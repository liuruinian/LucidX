package com.lucidx.auth.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("授权记录审计装饰")
class AuditAuthorizationServiceTest {

    private static final String TENANT_CLAIM = "tenant_id";

    private OAuth2AuthorizationService delegate;
    private AuthAuditService audit;
    private AuditAuthorizationService service;
    private RegisteredClient client;

    @BeforeEach
    void setUp() {
        delegate = mock(OAuth2AuthorizationService.class);
        audit = mock(AuthAuditService.class);
        service = new AuditAuthorizationService(delegate, audit);
        client = RegisteredClient.withId("client-1")
                .clientId("lucidx-bff")
                .clientSecret("{noop}secret")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost:3001/bff/callback")
                .scope("api")
                .build();
    }

    @Test
    @DisplayName("首次签发访问令牌记录 auth:token:issue，更新同令牌为 authorization:update")
    void saveShouldClassifyIssueAndUpdate() {
        OAuth2Authorization first = authorization("access-1", "refresh-1");
        when(delegate.findById(first.getId())).thenReturn(null);
        service.save(first);

        verify(delegate).save(first);
        verify(audit).emit(8L, "1001", "auth:token:issue", true, Map.of());

        OAuth2Authorization sameAccess = authorization("access-1", "refresh-1");
        when(delegate.findById(sameAccess.getId())).thenReturn(first);
        service.save(sameAccess);
        verify(audit).emit(8L, "1001", "auth:authorization:update", true, Map.of());
    }

    @Test
    @DisplayName("换发新访问令牌记录 auth:token:refresh；仅授权码记录 auth:code:issue")
    void saveShouldClassifyRefreshAndCodeIssue() {
        OAuth2Authorization old = authorization("access-old", "refresh-1");
        OAuth2Authorization refreshed = authorization("access-new", "refresh-1");
        when(delegate.findById(refreshed.getId())).thenReturn(old);
        service.save(refreshed);
        verify(audit).emit(8L, "1001", "auth:token:refresh", true, Map.of());

        OAuth2Authorization code = OAuth2Authorization.withRegisteredClient(client)
                .id(UUID.randomUUID().toString())
                .principalName("1001")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizedScopes(Set.of("api"))
                .attribute("lx_claims", Map.of(TENANT_CLAIM, 8L))
                .build();
        when(delegate.findById(code.getId())).thenReturn(null);
        service.save(code);
        verify(audit).emit(8L, "1001", "auth:code:issue", true, Map.of());
    }

    @Test
    @DisplayName("审计入队失败：新记录删除，旧记录恢复，异常向上抛出且不返回可用令牌")
    void saveShouldRollbackStoredAuthorizationWhenAuditFails() {
        OAuth2Authorization first = authorization("access-1", "refresh-1");
        IllegalStateException unavailable = new IllegalStateException("audit queue unavailable");
        when(delegate.findById(first.getId())).thenReturn(null);
        doThrow(unavailable).when(audit).emit(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());

        assertThatThrownBy(() -> service.save(first)).isSameAs(unavailable);
        verify(delegate).save(first);
        verify(delegate).remove(first);

        OAuth2Authorization old = authorization("access-old", "refresh-1");
        OAuth2Authorization replacement = authorization("access-new", "refresh-1");
        when(delegate.findById(replacement.getId())).thenReturn(old);
        assertThatThrownBy(() -> service.save(replacement)).isSameAs(unavailable);
        verify(delegate).remove(replacement);
        verify(delegate).save(old);
    }

    @Test
    @DisplayName("撤销授权记录 auth:token:revoke；查询透传委托存储")
    void removeShouldAuditAndLookupsDelegate() {
        OAuth2Authorization authorization = authorization("access-1", "refresh-1");
        service.remove(authorization);

        verify(delegate).remove(authorization);
        verify(audit).emit(8L, "1001", "auth:token:revoke", true, Map.of());

        OAuth2Authorization found = authorization("access-2", "refresh-2");
        when(delegate.findById("id-1")).thenReturn(found);
        when(delegate.findByToken("token-1", null)).thenReturn(found);
        org.assertj.core.api.Assertions.assertThat(service.findById("id-1")).isSameAs(found);
        org.assertj.core.api.Assertions.assertThat(service.findByToken("token-1", null)).isSameAs(found);
    }

    @Test
    @DisplayName("缺少可信租户声明或主体非数字 ID 时记录为无主体事件，不猜测身份")
    void recordShouldNotGuessUntrustedActor() {
        OAuth2Authorization anonymous = OAuth2Authorization.withRegisteredClient(client)
                .id(UUID.randomUUID().toString())
                .principalName("alice")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizedScopes(Set.of("api"))
                .accessToken(new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "access-anon",
                        Instant.now(), Instant.now().plus(Duration.ofMinutes(5)), Set.of("api")))
                .build();
        when(delegate.findById(anonymous.getId())).thenReturn(null);

        service.save(anonymous);

        verify(audit).emit(null, null, "auth:token:issue", true, Map.of());
    }

    private OAuth2Authorization authorization(String accessValue, String refreshValue) {
        Instant now = Instant.now();
        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                accessValue, now, now.plus(Duration.ofMinutes(10)), Set.of("api"));
        OAuth2RefreshToken refreshToken = new OAuth2RefreshToken(refreshValue, now, now.plus(Duration.ofDays(7)));
        return OAuth2Authorization.withRegisteredClient(client)
                .id("id-1")
                .principalName("1001")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizedScopes(Set.of("api"))
                .attribute("lx_claims", Map.of(TENANT_CLAIM, 8L, "tenant_code", "acme"))
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .build();
    }
}
