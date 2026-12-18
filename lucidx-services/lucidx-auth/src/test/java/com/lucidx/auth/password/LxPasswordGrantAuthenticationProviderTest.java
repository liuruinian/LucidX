package com.lucidx.auth.password;

import com.lucidx.api.system.RemotePermissionService;
import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.RemoteUserService;
import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.auth.audit.AuthAuditService;
import com.lucidx.auth.config.LxAuthorizationServerConfiguration;
import com.lucidx.auth.config.LxCredentialAuthenticator;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.InMemoryOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AccessTokenAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContext;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContextHolder;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * 密码模式签发链路：真 JwtGenerator + 真 JWKS 验签，远端契约用桩。
 */
@DisplayName("密码模式授权提供者")
class LxPasswordGrantAuthenticationProviderTest {

    private static final String ISSUER = "http://auth.test";
    private static final String PASSWORD = "Passw0rd!";

    private LxAuthorizationServerConfiguration configuration;
    private JWKSource<SecurityContext> jwkSource;
    private PasswordEncoder passwordEncoder;
    private OAuth2AuthorizationService authorizationService;
    private OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator;
    private RegisteredClient client;

    private static RemoteTenantService tenant(String status) {
        TenantInfoDTO dto = new TenantInfoDTO(1L, "acme", "ACME", "ENTERPRISE", "ROW", null, null,
            status, OffsetDateTime.now().plusDays(30), 0L);
        return new RemoteTenantService() {
            @Override
            public R<TenantInfoDTO> findByCode(String tenantCode) {
                return R.ok(dto);
            }

            @Override
            public R<TenantInfoDTO> findById(Long tenantId) {
                return R.ok(dto);
            }
        };
    }

    private static PermissionSnapshotDTO snapshot() {
        return new PermissionSnapshotDTO(1001L, 1L, "acme",
            List.of("ROLE_OPS"), List.of("system:user:list", "system:user:create"), 3L);
    }

    @BeforeEach
    void setUp() {
        configuration = new LxAuthorizationServerConfiguration();
        jwkSource = configuration.jwkSource();
        passwordEncoder = configuration.passwordEncoder();
        authorizationService = new InMemoryOAuth2AuthorizationService();
        tokenGenerator = configuration.lxTokenGenerator(jwkSource);
        client = RegisteredClient.withId("client-1")
            .clientId("lucidx-web")
            .clientSecret(passwordEncoder.encode("secret"))
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
            .authorizationGrantType(LxPasswordGrantAuthenticationToken.PASSWORD_GRANT_TYPE)
            .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
            .scope("api")
            .scope("profile")
            .build();
        AuthorizationServerContextHolder.setContext(new TestServerContext());
    }

    @AfterEach
    void tearDown() {
        AuthorizationServerContextHolder.resetContext();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("校验通过：签发 JWT，claims 含 tenant/roles/permissions/tsv，并写入授权记录")
    void shouldIssueJwtWithLucidxClaims() {
        LxPasswordGrantAuthenticationProvider provider = provider(tenant("ACTIVE"), user("ACTIVE"), snapshot());

        OAuth2AccessTokenAuthenticationToken result =
            (OAuth2AccessTokenAuthenticationToken) provider.authenticate(grant("api"));

        assertThat(result.getAccessToken()).isNotNull();
        assertThat(result.getRefreshToken()).isNotNull();
        JwtDecoder decoder = configuration.jwtDecoder(jwkSource);
        Jwt jwt = decoder.decode(result.getAccessToken().getTokenValue());
        assertThat(jwt.getSubject()).isEqualTo("1001");
        assertThat(jwt.getIssuer().toString()).isEqualTo(ISSUER);
        assertThat(((Number) jwt.getClaim("tenant_id")).longValue()).isEqualTo(1L);
        assertThat(jwt.getClaimAsString("tenant_code")).isEqualTo("acme");
        assertThat(jwt.getClaimAsString("isolation")).isEqualTo("ROW");
        assertThat(jwt.getClaimAsStringList("permissions"))
            .containsExactlyInAnyOrder("system:user:list", "system:user:create");
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("ROLE_OPS");
        assertThat(((Number) jwt.getClaim("tsv")).longValue()).isEqualTo(3L);

        OAuth2Authorization saved = authorizationService.findByToken(
            result.getRefreshToken().getTokenValue(), null);
        assertThat(saved).isNotNull();
        assertThat(saved.getPrincipalName()).isEqualTo("1001");
        assertThat((Object) saved.getAttribute("lx_claims")).isInstanceOf(Map.class);
    }

    @Test
    @DisplayName("密码错误：invalid_grant，且不区分用户不存在")
    void wrongPasswordShouldFailWithInvalidGrant() {
        LxPasswordGrantAuthenticationProvider provider = provider(tenant("ACTIVE"), user("ACTIVE"), snapshot());
        LxPasswordGrantAuthenticationToken token = grant("api", "wrong");

        assertThatThrownBy(() -> provider.authenticate(token))
            .isInstanceOf(OAuth2AuthenticationException.class)
            .satisfies(e -> assertThat(((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo("invalid_grant"));
    }

    @Test
    @DisplayName("租户停用：invalid_grant")
    void disabledTenantShouldFail() {
        LxPasswordGrantAuthenticationProvider provider = provider(tenant("DISABLED"), user("ACTIVE"), snapshot());

        assertThatThrownBy(() -> provider.authenticate(grant("api")))
            .isInstanceOf(OAuth2AuthenticationException.class)
            .hasMessageContaining("租户");
    }

    @Test
    @DisplayName("远端权限服务失败：失败关闭，不签发令牌")
    void remoteFailureShouldFailClosed() {
        RemotePermissionService failing = (tenantId, userId) -> R.fail(ErrorCode.REMOTE_CALL_FAILED, "system down");
        LxPasswordGrantAuthenticationProvider provider =
            provider(tenant("ACTIVE"), user("ACTIVE"), failing);

        assertThatThrownBy(() -> provider.authenticate(grant("api")))
            .isInstanceOf(OAuth2AuthenticationException.class)
            .satisfies(e -> assertThat(((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo("server_error"));
        assertThat(authorizationService.findByToken("anything", null)).isNull();
    }

    private LxPasswordGrantAuthenticationProvider provider(RemoteTenantService tenants,
                                                           RemoteUserService users,
                                                           PermissionSnapshotDTO fixedSnapshot) {
        RemotePermissionService permissions = (tenantId, userId) -> R.ok(fixedSnapshot);
        return provider(tenants, users, permissions);
    }

    private LxPasswordGrantAuthenticationProvider provider(RemoteTenantService tenants,
                                                           RemoteUserService users,
                                                           RemotePermissionService permissions) {
        LxCredentialAuthenticator authenticator = new LxCredentialAuthenticator(
            tenants, users, permissions, passwordEncoder, Clock.systemUTC(), mock(AuthAuditService.class));
        return new LxPasswordGrantAuthenticationProvider(authenticator, tokenGenerator, authorizationService);
    }

    private LxPasswordGrantAuthenticationToken grant(String scope) {
        return grant(scope, PASSWORD);
    }

    private LxPasswordGrantAuthenticationToken grant(String scope, String password) {
        OAuth2ClientAuthenticationToken clientPrincipal = new OAuth2ClientAuthenticationToken(
            client, ClientAuthenticationMethod.CLIENT_SECRET_BASIC, "secret");
        Map<String, Object> params = new HashMap<>();
        params.put(LxPasswordGrantAuthenticationToken.PARAM_USERNAME, "alice");
        params.put(LxPasswordGrantAuthenticationToken.PARAM_PASSWORD, password);
        params.put(LxPasswordGrantAuthenticationToken.PARAM_TENANT_CODE, "acme");
        params.put(LxPasswordGrantAuthenticationToken.PARAM_SCOPES, Set.of(scope));
        return new LxPasswordGrantAuthenticationToken(clientPrincipal, params);
    }

    private RemoteUserService user(String status) {
        UserAuthSnapshotDTO dto = new UserAuthSnapshotDTO(1001L, 1L, "acme", "alice", "爱丽丝",
            passwordEncoder.encode(PASSWORD), status);
        return new RemoteUserService() {
            @Override
            public R<Long> resolveOidc(OidcIdentity identity) {
                throw new UnsupportedOperationException();
            }

            @Override
            public R<UserAuthSnapshotDTO> findForAuthentication(String tenantCode, String username) {
                return R.ok(dto);
            }

            @Override
            public R<UserAuthSnapshotDTO> findById(Long userId) {
                return R.ok(dto);
            }
        };
    }

    /**
     * 测试用授权服务器上下文：只需要 issuer
     */
    private class TestServerContext implements AuthorizationServerContext {

        @Override
        public String getIssuer() {
            return ISSUER;
        }

        @Override
        public AuthorizationServerSettings getAuthorizationServerSettings() {
            return AuthorizationServerSettings.builder().issuer(ISSUER).build();
        }
    }
}
