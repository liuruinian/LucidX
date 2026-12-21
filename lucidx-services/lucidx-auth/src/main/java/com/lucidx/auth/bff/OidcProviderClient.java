package com.lucidx.auth.bff;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 标准 OIDC 授权码 + PKCE 上游适配。
 *
 * <p>只访问受控配置中的 HTTPS 端点；授权码换取使用服务端持有的 client 凭据与 PKCE verifier，
 * ID Token 由 Nimbus 完成签名、issuer 与有效期验证，再额外校验 aud/azp/nonce/iat/sub。
 * 任何上游故障或校验失败都失败关闭，不建立本地会话。</p>
 */
@Service
public class OidcProviderClient {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final OidcProperties config;
    private final RestTemplate http;
    private final Map<String, JwtDecoder> decoders = new ConcurrentHashMap<>();

    @Autowired
    public OidcProviderClient(OidcProperties config) {
        this(config, defaultHttp());
    }

    OidcProviderClient(OidcProperties config, RestTemplate http) {
        this.config = config;
        this.http = http;
    }

    private static RestTemplate defaultHttp() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        return new RestTemplate(factory);
    }

    private static boolean upstreamCause(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof RestClientException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    static String validatedSubject(Jwt jwt, String clientId, String nonce, Instant now) {
        List<String> audience = jwt.getAudience();
        boolean trustedAudience = audience != null && audience.contains(clientId)
            && (audience.size() == 1 || (jwt.hasClaim("azp") && clientId.equals(jwt.getClaim("azp"))));
        boolean trustedAzp = !jwt.hasClaim("azp") || clientId.equals(jwt.getClaim("azp"));
        if (!trustedAudience || !trustedAzp
            || nonce == null || nonce.isBlank() || !nonce.equals(jwt.getClaim("nonce"))
            || jwt.getIssuedAt() == null || jwt.getIssuedAt().isAfter(now.plusSeconds(60))
            || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(now)
            || !jwt.getExpiresAt().isAfter(jwt.getIssuedAt())
            || !(jwt.getClaims().get("sub") instanceof String subject)
            || subject.isBlank() || subject.length() > 255) {
            throw new IllegalArgumentException("企业身份令牌无效");
        }
        return subject;
    }

    private static void requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException("企业身份参数无效: " + field);
        }
    }

    OidcProperties.Provider provider(String tenant) {
        var provider = config.tenants().get(tenant);
        if (provider == null) {
            throw new IllegalArgumentException("此租户未启用企业登录");
        }
        return provider;
    }

    String authorizationUrl(String tenant, String state, String nonce, String challenge) {
        var p = provider(tenant);
        requireText(state, "state", 256);
        requireText(nonce, "nonce", 256);
        requireText(challenge, "code_challenge", 128);
        return UriComponentsBuilder.fromUri(p.authorizationUri())
            .queryParam("response_type", "code")
            .queryParam("scope", "openid")
            .queryParam("client_id", p.clientId())
            .queryParam("redirect_uri", p.redirectUri().toString())
            .queryParam("state", state)
            .queryParam("nonce", nonce)
            .queryParam("code_challenge", challenge)
            .queryParam("code_challenge_method", "S256")
            .build().encode(StandardCharsets.UTF_8).toUriString();
    }

    String subject(String tenant, String code, String verifier, String nonce) {
        var p = provider(tenant);
        requireText(code, "code", 8192);
        requireText(verifier, "code_verifier", 128);
        requireText(nonce, "nonce", 256);

        var form = new LinkedMultiValueMap<String, String>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("code_verifier", verifier);
        form.add("redirect_uri", p.redirectUri().toString());
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.setBasicAuth(URLEncoder.encode(p.clientId(), StandardCharsets.UTF_8),
            URLEncoder.encode(p.clientSecret(), StandardCharsets.UTF_8));

        JsonNode response;
        try {
            String responseBody = http.postForObject(p.tokenUri(), new HttpEntity<>(form, headers), String.class);
            response = responseBody == null ? null : JSON.readTree(responseBody);
        } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
            throw new IllegalArgumentException("企业身份令牌缺失", error);
        } catch (RestClientException error) {
            throw new UpstreamUnavailable("企业身份服务暂不可用", error);
        }
        if (response == null || !response.path("id_token").isTextual()
            || response.path("id_token").textValue().isBlank()
            || response.path("id_token").textValue().length() > 16384) {
            throw new IllegalArgumentException("企业身份令牌缺失");
        }

        Jwt jwt;
        try {
            JwtDecoder decoder = decoders.computeIfAbsent(tenant, ignored -> createDecoder(p));
            jwt = decoder.decode(response.get("id_token").textValue());
        } catch (JwtException error) {
            if (upstreamCause(error)) {
                throw new UpstreamUnavailable("企业身份服务暂不可用", error);
            }
            throw new IllegalArgumentException("企业身份令牌无效");
        }
        return validatedSubject(jwt, p.clientId(), nonce, Instant.now());
    }

    private JwtDecoder createDecoder(OidcProperties.Provider p) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(p.jwksUri().toString())
            .restOperations(http)
            .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(p.issuer().toString()));
        return decoder;
    }

    /**
     * 上游网络/HTTP 故障专用异常，控制器映射为 503，不与参数或令牌校验失败混淆。
     */
    static final class UpstreamUnavailable extends RuntimeException {
        UpstreamUnavailable(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
