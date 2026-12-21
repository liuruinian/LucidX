package com.lucidx.auth.bff;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

@DisplayName("OIDC 上游客户端")
class OidcProviderClientTest {

    private static final String TENANT = "acme";
    private static final String ISSUER = "https://idp.example.com";
    private static final String TOKEN_URI = "https://idp.example.com/token";
    private static final String JWKS_URI = "https://idp.example.com/jwks";
    private static final String REDIRECT_URI = "https://app.example.com/bff/auth/oidc/callback/acme";
    private static final String CLIENT_ID = "client id";
    private static final String CLIENT_SECRET = java.util.UUID.randomUUID() + " &";
    private static final String VERIFIER = "verifier-1";
    private static final String NONCE = "nonce-1";

    private static RSAKey signingKey;
    private static RSAKey rogueKey;

    private RestTemplate rest;
    private MockRestServiceServer server;
    private OidcProviderClient client;

    @BeforeAll
    static void generateKeys() throws Exception {
        signingKey = new RSAKeyGenerator(2048).keyID("kid-1").generate();
        rogueKey = new RSAKeyGenerator(2048).keyID("kid-1").generate();
    }

    private static String basicAuth() {
        return "Basic " + Base64.getEncoder().encodeToString(
            ("client+id:" + CLIENT_SECRET.replace(" ", "+").replace("&", "%26")).getBytes(StandardCharsets.UTF_8));
    }

    private static String idToken(RSAKey key, JWTClaimsSet.Builder claims) throws Exception {
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
            claims.build());
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private static JWTClaimsSet.Builder validClaims() {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
            .issuer(ISSUER)
            .subject("sub-1")
            .audience(CLIENT_ID)
            .claim("nonce", NONCE)
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(300)));
    }

    private static Map<String, String> parseQuery(String url) {
        String query = URI.create(url).getRawQuery();
        Map<String, String> parsed = new LinkedHashMap<>();
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            parsed.put(URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8),
                URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8));
        }
        return parsed;
    }

    @BeforeEach
    void setUp() {
        rest = new RestTemplate();
        server = MockRestServiceServer.bindTo(rest).build();
        OidcProperties.Provider provider = new OidcProperties.Provider(
            URI.create(ISSUER), URI.create("https://idp.example.com/authorize"), URI.create(TOKEN_URI),
            URI.create(JWKS_URI), URI.create(REDIRECT_URI), CLIENT_ID, CLIENT_SECRET);
        client = new OidcProviderClient(new OidcProperties(Map.of(TENANT, provider)), rest);
    }

    @AfterEach
    void verifyServer() {
        server.verify();
    }

    private void expectJwks(RSAKey key) {
        server.expect(requestTo(JWKS_URI)).andExpect(method(org.springframework.http.HttpMethod.GET))
            .andRespond(withSuccess(new JWKSet(key.toPublicJWK()).toString(), MediaType.APPLICATION_JSON));
    }

    @Test
    @DisplayName("授权地址包含标准 OIDC + PKCE 参数，并对参数值编码")
    void authorizationUrlShouldContainStandardParameters() {
        String url = client.authorizationUrl(TENANT, "state 1", "nonce/1", "c".repeat(43));

        assertThat(url).startsWith("https://idp.example.com/authorize?");
        Map<String, String> params = parseQuery(url);
        assertThat(params).containsEntry("response_type", "code")
            .containsEntry("scope", "openid")
            .containsEntry("client_id", CLIENT_ID)
            .containsEntry("redirect_uri", REDIRECT_URI)
            .containsEntry("state", "state 1")
            .containsEntry("nonce", "nonce/1")
            .containsEntry("code_challenge", "c".repeat(43))
            .containsEntry("code_challenge_method", "S256");
    }

    @Test
    @DisplayName("未配置租户或参数缺失/超长时拒绝发起授权")
    void authorizationUrlShouldRejectInvalidInput() {
        assertThatThrownBy(() -> client.authorizationUrl("unknown", "s", "n", "c".repeat(43)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("未启用企业登录");
        assertThatThrownBy(() -> client.authorizationUrl(TENANT, " ", "n", "c".repeat(43)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("state");
        assertThatThrownBy(() -> client.authorizationUrl(TENANT, "s", "n".repeat(257), "c".repeat(43)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("nonce");
        assertThatThrownBy(() -> client.authorizationUrl(TENANT, "s", "n", "c".repeat(129)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("code_challenge");
        assertThatThrownBy(() -> client.authorizationUrl(TENANT, "s", "n", null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("code_challenge");
    }

    @Test
    @DisplayName("换取并校验 ID Token：Basic Auth + 表单参数，通过后返回 subject")
    void subjectShouldExchangeCodeAndValidateIdToken() throws Exception {
        server.expect(requestTo(TOKEN_URI))
            .andExpect(method(org.springframework.http.HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, basicAuth()))
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
            .andExpect(content().string(containsString("grant_type=authorization_code")))
            .andExpect(content().string(containsString("code=the+code")))
            .andExpect(content().string(containsString("code_verifier=" + VERIFIER)))
            .andExpect(content().string(containsString("redirect_uri=")))
            .andExpect(content().string(not(containsString("client_secret="))))
            .andRespond(withSuccess("{\"id_token\":\"" + idToken(signingKey, validClaims()) + "\"}",
                MediaType.APPLICATION_JSON));
        expectJwks(signingKey);

        assertThat(client.subject(TENANT, "the code", VERIFIER, NONCE)).isEqualTo("sub-1");
    }

    @Test
    @DisplayName("令牌端点上送失败或 HTTP 错误：映射为上游不可用")
    void tokenEndpointFailureShouldMapToUpstreamUnavailable() {
        server.expect(requestTo(TOKEN_URI)).andRespond(withException(new IOException("connection reset")));
        assertThatThrownBy(() -> client.subject(TENANT, "code-1", VERIFIER, NONCE))
            .isInstanceOf(OidcProviderClient.UpstreamUnavailable.class)
            .hasMessageContaining("暂不可用");

        server.reset();
        server.expect(requestTo(TOKEN_URI)).andRespond(withServerError());
        assertThatThrownBy(() -> client.subject(TENANT, "code-1", VERIFIER, NONCE))
            .isInstanceOf(OidcProviderClient.UpstreamUnavailable.class);
    }

    @Test
    @DisplayName("JWKS 拉取失败：映射为上游不可用")
    void jwksFailureShouldMapToUpstreamUnavailable() throws Exception {
        server.expect(requestTo(TOKEN_URI))
            .andRespond(withSuccess("{\"id_token\":\"" + idToken(signingKey, validClaims()) + "\"}",
                MediaType.APPLICATION_JSON));
        server.expect(requestTo(JWKS_URI)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.subject(TENANT, "code-1", VERIFIER, NONCE))
            .isInstanceOf(OidcProviderClient.UpstreamUnavailable.class);
    }

    @Test
    @DisplayName("缺令牌、签名错误、issuer 错误：按令牌无效拒绝")
    void invalidTokenShouldBeRejected() throws Exception {
        server.expect(requestTo(TOKEN_URI))
            .andRespond(withSuccess("{\"token_type\":\"Bearer\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.subject(TENANT, "code-1", VERIFIER, NONCE))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("令牌缺失");

        server.reset();
        server.expect(requestTo(TOKEN_URI))
            .andRespond(withSuccess("{\"id_token\":\"" + "x".repeat(16385) + "\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.subject(TENANT, "code-1", VERIFIER, NONCE))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("令牌缺失");

        server.reset();
        server.expect(requestTo(TOKEN_URI))
            .andRespond(withSuccess("{\"id_token\":\"" + idToken(rogueKey, validClaims()) + "\"}",
                MediaType.APPLICATION_JSON));
        expectJwks(signingKey);
        assertThatThrownBy(() -> client.subject(TENANT, "code-1", VERIFIER, NONCE))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("令牌无效");

        server.reset();
        server.expect(requestTo(TOKEN_URI))
            .andRespond(withSuccess("{\"id_token\":\"" + idToken(signingKey,
                validClaims().issuer("https://evil.example.com")) + "\"}", MediaType.APPLICATION_JSON));
        // 新的客户端实例避免复用已缓存的解码器配置
        OidcProviderClient other = new OidcProviderClient(new OidcProperties(Map.of(TENANT,
            new OidcProperties.Provider(URI.create(ISSUER), URI.create("https://idp.example.com/authorize"),
                URI.create(TOKEN_URI), URI.create(JWKS_URI), URI.create(REDIRECT_URI),
                CLIENT_ID, CLIENT_SECRET))), rest);
        expectJwks(signingKey);
        assertThatThrownBy(() -> other.subject(TENANT, "code-1", VERIFIER, NONCE))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("令牌无效");
    }

    @Test
    @DisplayName("换取前校验授权码、verifier 与 nonce 非空且长度受限")
    void subjectShouldRejectInvalidArguments() {
        for (String[] args : new String[][]{
            {null, VERIFIER, NONCE}, {" ", VERIFIER, NONCE}, {"c".repeat(8193), VERIFIER, NONCE},
            {"code", null, NONCE}, {"code", "v".repeat(129), NONCE},
            {"code", VERIFIER, null}, {"code", VERIFIER, "n".repeat(257)}
        }) {
            assertThatThrownBy(() -> client.subject(TENANT, args[0], args[1], args[2]))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("企业身份参数无效");
        }
    }
}
