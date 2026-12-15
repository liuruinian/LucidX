package com.lucidx.auth.password;

import com.lucidx.api.system.RemotePermissionService;
import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.RemoteUserService;
import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.core.R;
import com.lucidx.common.core.constant.LxConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 密码模式授权提供者：企业编码 + 用户名 + 密码 → JWT。
 *
 * <p>验证全部走 system 内部契约（租户、用户、权限各一次），口令比对用 BCrypt；
 * 任何失败都收敛为 {@code invalid_grant}，不区分"用户不存在"与"密码错误"。</p>
 */
public class LxPasswordGrantAuthenticationProvider implements AuthenticationProvider {

    private static final Logger log = LoggerFactory.getLogger(LxPasswordGrantAuthenticationProvider.class);

    private final RemoteTenantService remoteTenantService;
    private final RemoteUserService remoteUserService;
    private final RemotePermissionService remotePermissionService;
    private final PasswordEncoder passwordEncoder;
    private final OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator;
    private final OAuth2AuthorizationService authorizationService;

    public LxPasswordGrantAuthenticationProvider(RemoteTenantService remoteTenantService,
                                                 RemoteUserService remoteUserService,
                                                 RemotePermissionService remotePermissionService,
                                                 PasswordEncoder passwordEncoder,
                                                 OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator,
                                                 OAuth2AuthorizationService authorizationService) {
        this.remoteTenantService = remoteTenantService;
        this.remoteUserService = remoteUserService;
        this.remotePermissionService = remotePermissionService;
        this.passwordEncoder = passwordEncoder;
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

        // 1) 租户：停用或过期直接拒绝（令牌一旦签出，业务侧不会再判租户状态）
        TenantInfoDTO tenant = requireSuccess(remoteTenantService.findByCode(tenantCode), "租户");
        if (!tenant.usable(OffsetDateTime.now())) {
            throw invalidGrant("租户已停用或已到期");
        }

        // 2) 用户与口令
        UserAuthSnapshotDTO user = requireSuccess(remoteUserService.findForAuthentication(tenantCode, username), "用户");
        if (!user.active() || user.passwordHash() == null
                || !passwordEncoder.matches(password, user.passwordHash())) {
            throw invalidGrant("用户名或密码错误");
        }

        // 3) 权限快照：角色、权限、会话版本一次性取全
        PermissionSnapshotDTO snapshot = requireSuccess(
                remotePermissionService.loadSnapshot(tenant.tenantId(), user.userId()), "权限");

        Map<String, Object> claims = buildClaims(tenant, snapshot);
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

    private Map<String, Object> buildClaims(TenantInfoDTO tenant, PermissionSnapshotDTO snapshot) {
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put(LxConstants.CLAIM_TENANT_ID, tenant.tenantId());
        claims.put(LxConstants.CLAIM_TENANT_CODE, tenant.tenantCode());
        claims.put(LxConstants.CLAIM_ISOLATION, tenant.isolationMode());
        claims.put(LxConstants.CLAIM_PERMISSIONS, snapshot.permissions());
        claims.put(LxConstants.CLAIM_ROLES, snapshot.roles());
        claims.put(LxConstants.CLAIM_TSV, snapshot.sessionVersionOrZero());
        return claims;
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

    private <T> T requireSuccess(R<? extends T> result, String what) {
        if (result == null || !result.isSuccess() || result.data() == null) {
            String reason = result == null ? "无响应" : result.msg();
            throw invalidGrant("获取" + what + "失败: " + reason);
        }
        return result.data();
    }

    private static OAuth2AccessToken toAccessToken(OAuth2Token token) {
        if (token instanceof OAuth2AccessToken accessToken) {
            return accessToken;
        }
        // JWT 生成器返回 Jwt（OAuth2Token 子类型），包装成 access token 以便写入授权记录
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
