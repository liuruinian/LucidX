package com.lucidx.auth.bff;

import com.lucidx.auth.config.LxCredentialAuthenticator;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * BFF 专用登录适配：校验凭证后直接签发一次性 authorization code。
 *
 * <p>浏览器不访问本端点；BFF 使用共享内部令牌 + 客户端密钥调用，随后在标准 token 端点
 * 用 PKCE verifier 换取令牌。授权码 2 分钟过期且只能使用一次。</p>
 */
@RestController
@RequestMapping("/internal/bff/authorize")
public class LxBffAuthorizationController {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();

    private final RegisteredClientRepository registeredClientRepository;
    private final PasswordEncoder passwordEncoder;
    private final LxCredentialAuthenticator credentialAuthenticator;
    private final OAuth2AuthorizationService authorizationService;

    public LxBffAuthorizationController(RegisteredClientRepository registeredClientRepository,
                                        PasswordEncoder passwordEncoder,
                                        LxCredentialAuthenticator credentialAuthenticator,
                                        OAuth2AuthorizationService authorizationService) {
        this.registeredClientRepository = registeredClientRepository;
        this.passwordEncoder = passwordEncoder;
        this.credentialAuthenticator = credentialAuthenticator;
        this.authorizationService = authorizationService;
    }

    @PostMapping
    public R<AuthorizationCodeResponse> authorize(@RequestBody AuthorizationCodeRequest request) {
        RegisteredClient client = registeredClientRepository.findByClientId(request.clientId());
        if (client == null || !passwordEncoder.matches(request.clientSecret(), client.getClientSecret())) {
            throw new IllegalArgumentException("客户端认证失败");
        }
        if (!client.getAuthorizationGrantTypes().contains(
                org.springframework.security.oauth2.core.AuthorizationGrantType.AUTHORIZATION_CODE)) {
            throw new IllegalArgumentException("客户端不支持授权码模式");
        }
        if (!Boolean.TRUE.equals(client.getClientSettings().isRequireProofKey())) {
            throw new IllegalArgumentException("BFF 客户端必须强制 PKCE");
        }
        if (request.redirectUri() == null || !client.getRedirectUris().contains(request.redirectUri())) {
            throw new IllegalArgumentException("redirect_uri 不在白名单内");
        }
        if (!"S256".equals(request.codeChallengeMethod())
                || request.codeChallenge() == null
                || !request.codeChallenge().matches("[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("仅支持 S256 PKCE");
        }

        Set<String> scopes = parseScopes(request.scope());
        if (!client.getScopes().containsAll(scopes)) {
            throw new IllegalArgumentException("scope 超出客户端允许范围");
        }

        LxCredentialAuthenticator.AuthenticatedCredential credential = credentialAuthenticator.authenticate(
                request.tenantCode(), request.username(), request.password());
        Instant issuedAt = Instant.now();
        String code = randomToken();
        OAuth2AuthorizationCode authorizationCode = new OAuth2AuthorizationCode(
                code, issuedAt, issuedAt.plus(2, ChronoUnit.MINUTES));

        OAuth2AuthorizationRequest authorizationRequest = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("/oauth2/authorize")
                .clientId(client.getClientId())
                .redirectUri(request.redirectUri())
                .scopes(scopes)
                .state(request.state())
                .additionalParameters(Map.of(
                        "code_challenge", request.codeChallenge(),
                        "code_challenge_method", "S256"))
                .build();

        OAuth2Authorization authorization = OAuth2Authorization.withRegisteredClient(client)
                .id(randomToken())
                .principalName(String.valueOf(credential.user().userId()))
                .authorizationGrantType(org.springframework.security.oauth2.core.AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizedScopes(scopes)
                .attribute(OAuth2AuthorizationRequest.class.getName(), authorizationRequest)
                .attribute("code_challenge", request.codeChallenge())
                .attribute("code_challenge_method", "S256")
                .attribute("state", request.state())
                .attribute("nonce", request.nonce())
                .attribute("lx_claims", credential.claims())
                .attribute(java.security.Principal.class.getName(),
                        new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                                String.valueOf(credential.user().userId()), null, java.util.List.of()))
                .token(authorizationCode)
                .build();
        authorizationService.save(authorization);
        return R.ok(new AuthorizationCodeResponse(code, request.redirectUri()));
    }

    @ExceptionHandler(OAuth2AuthenticationException.class)
    public ResponseEntity<R<Void>> handleAuthenticationError(OAuth2AuthenticationException error) {
        if (OAuth2ErrorCodes.INVALID_GRANT.equals(error.getError().getErrorCode())) {
            return ResponseEntity.status(401)
                    .body(R.fail(ErrorCode.UNAUTHORIZED, "租户编码、用户名或密码不正确"));
        }
        return ResponseEntity.status(503)
                .body(R.fail(ErrorCode.REMOTE_CALL_FAILED, "登录服务暂不可用，请稍后重试"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<R<Void>> handleBadRequest(IllegalArgumentException error) {
        return ResponseEntity.badRequest().body(R.fail(ErrorCode.PARAM_INVALID, error.getMessage()));
    }

    private static Set<String> parseScopes(String raw) {
        Set<String> scopes = new LinkedHashSet<>();
        if (raw != null) {
            for (String scope : raw.split("\\s+")) {
                if (!scope.isBlank()) scopes.add(scope.trim());
            }
        }
        if (scopes.isEmpty()) throw new IllegalArgumentException("scope 不能为空");
        return scopes;
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return BASE64_URL.encodeToString(bytes);
    }

    public record AuthorizationCodeRequest(
            String tenantCode,
            String username,
            String password,
            String clientId,
            String clientSecret,
            String redirectUri,
            String scope,
            String state,
            String nonce,
            String codeChallenge,
            String codeChallengeMethod
    ) {
    }

    public record AuthorizationCodeResponse(String code, String redirectUri) {
    }
}
