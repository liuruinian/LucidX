package com.lucidx.auth.password;

import com.lucidx.auth.config.LxCredentialAuthenticator;
import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AccessTokenAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContext;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContextHolder;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.springframework.security.oauth2.server.authorization.token.DefaultOAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 密码模式授权提供者：企业编码 + 用户名 + 密码 → JWT。
 *
 * <p>凭证校验与 BFF 授权码适配共用 {@link LxCredentialAuthenticator}；任何失败都收敛为
 * invalid_grant/server_error，不区分用户不存在与密码错误，也不透传远端内部原因。</p>
 */
public class LxPasswordGrantAuthenticationProvider implements AuthenticationProvider {

    private static final Logger log = LoggerFactory.getLogger(LxPasswordGrantAuthenticationProvider.class);

    private final LxCredentialAuthenticator credentialAuthenticator;
    private final OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator;
    private final OAuth2AuthorizationService authorizationService;

    public LxPasswordGrantAuthenticationProvider(LxCredentialAuthenticator credentialAuthenticator,
                                                 OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator,
                                                 OAuth2AuthorizationService authorizationService) {
        this.credentialAuthenticator = credentialAuthenticator;
        this.tokenGenerator = tokenGenerator;
        this.authorizationService = authorizationService;
    }

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        LxPasswordGrantAuthenticationToken passwordGrant = (LxPasswordGrantAuthenticationToken) authentication;
        OAuth2ClientAuthenticationToken clientPrincipal = (OAuth2ClientAuthenticationToken) passwordGrant.getPrincipal();
        RegisteredClient registeredClient = clientPrincipal.getRegisteredClient();
        if (registeredClient == null
                || !registeredClient.getAuthorizationGrantTypes().contains(LxPasswordGrantAuthenticationToken.PASSWORD_GRANT_TYPE)) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.UNAUTHORIZED_CLIENT);
        }

        Map<String, Object> params = passwordGrant.getAdditionalParameters();
        String tenantCode = trimToNull((String) params.get(LxPasswordGrantAuthenticationToken.PARAM_TENANT_CODE));
        String username = trimToNull((String) params.get(LxPasswordGrantAuthenticationToken.PARAM_USERNAME));
        String password = (String) params.get(LxPasswordGrantAuthenticationToken.PARAM_PASSWORD);
        if (tenantCode == null || username == null || password == null) {
            throw invalidGrant("缺少 tenant_code / username / password");
        }
        Set<String> authorizedScopes = resolveScopes(params, registeredClient);

        LxCredentialAuthenticator.AuthenticatedCredential credential =
                credentialAuthenticator.authenticate(tenantCode, username, password);
        UserAuthSnapshotDTO user = credential.user();
        PermissionSnapshotDTO snapshot = credential.snapshot();
        Map<String, Object> claims = credential.claims();

        Map<String, Object> grantParams = new HashMap<>(params);
        grantParams.put(LxPasswordGrantAuthenticationToken.PARAM_CLAIMS, claims);
        LxPasswordGrantAuthenticationToken grantWithClaims =
                new LxPasswordGrantAuthenticationToken(clientPrincipal, grantParams);

        // 令牌主体：用户名即 userId（JWT 的 sub），刷新时原样沿用
        Authentication userPrincipal = new UsernamePasswordAuthenticationToken(
                String.valueOf(user.userId()), null, List.of());

        AuthorizationServerContext serverContext = AuthorizationServerContextHolder.getContext();
        OAuth2TokenContext accessContext = DefaultOAuth2TokenContext.builder()
                .registeredClient(registeredClient)
                .principal(userPrincipal)
                .authorizationServerContext(serverContext)
                .authorizedScopes(authorizedScopes)
                .tokenType(OAuth2TokenType.ACCESS_TOKEN)
                .authorizationGrantType(LxPasswordGrantAuthenticationToken.PASSWORD_GRANT_TYPE)
                .authorizationGrant(grantWithClaims)
                .build();
        OAuth2Token generatedAccess = tokenGenerator.generate(accessContext);
        if (generatedAccess == null) {
            throw new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.SERVER_ERROR,
                    "无法生成 access_token", null));
        }
        OAuth2AccessToken accessToken = toAccessToken(generatedAccess);

        OAuth2RefreshToken refreshToken = null;
        if (registeredClient.getAuthorizationGrantTypes().contains(AuthorizationGrantType.REFRESH_TOKEN)) {
            OAuth2TokenContext refreshContext = DefaultOAuth2TokenContext.builder()
                    .registeredClient(registeredClient)
                    .principal(userPrincipal)
                    .authorizationServerContext(serverContext)
                    .authorizedScopes(authorizedScopes)
                    .tokenType(OAuth2TokenType.REFRESH_TOKEN)
                    .authorizationGrantType(LxPasswordGrantAuthenticationToken.PASSWORD_GRANT_TYPE)
                    .authorizationGrant(grantWithClaims)
                    .build();
            OAuth2Token generatedRefresh = tokenGenerator.generate(refreshContext);
            if (generatedRefresh instanceof OAuth2RefreshToken token) {
                refreshToken = token;
            }
        }

        OAuth2Authorization.Builder authorizationBuilder = OAuth2Authorization
                .withRegisteredClient(registeredClient)
                .id(java.util.UUID.randomUUID().toString())
                .principalName(String.valueOf(user.userId()))
                .authorizationGrantType(LxPasswordGrantAuthenticationToken.PASSWORD_GRANT_TYPE)
                .authorizedScopes(authorizedScopes)
                // SAS 刷新令牌时按 Principal.class.getName() 取原认证主体，key 必须逐字一致
                .attribute(java.security.Principal.class.getName(), userPrincipal)
                // 刷新令牌时原样带回这些 claims，避免刷新后权限字段丢失
                .attribute(LxPasswordGrantAuthenticationToken.PARAM_CLAIMS, claims)
                .token(accessToken);
        if (refreshToken != null) {
            authorizationBuilder.refreshToken(refreshToken);
        }
        OAuth2Authorization authorization = authorizationBuilder.build();
        authorizationService.save(authorization);

        log.info("密码模式签发令牌: tenant={}, userId={}, roles={}, permissions={}, tsv={}",
                tenantCode, user.userId(), snapshot.roles().size(), snapshot.permissions().size(),
                snapshot.sessionVersionOrZero());
        return new OAuth2AccessTokenAuthenticationToken(registeredClient, clientPrincipal, accessToken, refreshToken);
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return LxPasswordGrantAuthenticationToken.class.isAssignableFrom(authentication);
    }

    private Set<String> resolveScopes(Map<String, Object> params, RegisteredClient registeredClient) {
        Set<String> requested = new LinkedHashSet<>();
        Object raw = params.get(LxPasswordGrantAuthenticationToken.PARAM_SCOPES);
        if (raw instanceof Collection<?> collection) {
            collection.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .forEach(requested::add);
        }
        if (requested.isEmpty()) {
            return new LinkedHashSet<>(registeredClient.getScopes());
        }
        if (!registeredClient.getScopes().containsAll(requested)) {
            throw invalidGrant("请求的 scope 超出客户端允许范围");
        }
        return requested;
    }

    private static OAuth2AccessToken toAccessToken(OAuth2Token token) {
        if (token instanceof OAuth2AccessToken accessToken) {
            return accessToken;
        }
        return new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, token.getTokenValue(),
                token.getIssuedAt(), token.getExpiresAt(), Set.of(OAuth2TokenFormat.SELF_CONTAINED.getValue()));
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static OAuth2AuthenticationException invalidGrant(String message) {
        return new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.INVALID_GRANT, message, null));
    }
}
