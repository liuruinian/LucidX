package com.lucidx.bff.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.client.reactive.MockClientHttpRequest;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BFF 授权服务客户端")
class BffAuthClientTest {

    private static final String INTERNAL_TOKEN = java.util.UUID.randomUUID().toString();

    private static ClientResponse json(HttpStatus status, String body) {
        return ClientResponse.create(status)
            .header("Content-Type", "application/json")
            .body(body)
            .build();
    }

    private static LxBffProperties properties() {
        LxBffProperties properties = new LxBffProperties();
        properties.getAuth().setInternalToken(INTERNAL_TOKEN);
        properties.getAuth().setClientId("lucidx-bff");
        properties.getAuth().setClientSecret("client-secret");
        properties.getAuth().setRedirectUri("http://localhost:3001/bff/callback");
        return properties;
    }

    private static BffAuthClient client(Function<ClientRequest, Mono<ClientResponse>> responder,
                                        AtomicReference<ClientRequest> captured) {
        WebClient webClient = WebClient.builder()
            .exchangeFunction(request -> {
                if (captured != null) captured.set(request);
                return responder.apply(request);
            })
            .build();
        return new BffAuthClient(webClient, properties(), new ObjectMapper());
    }

    private static BffAuthClient client(HttpStatus status, String body) {
        return client(request -> Mono.just(json(status, body)), null);
    }

    private static BffAuthClient client(Mono<ClientResponse> response, AtomicReference<ClientRequest> captured) {
        return client(request -> response, captured);
    }

    private static String body(ClientRequest request) {
        MockClientHttpRequest mock = new MockClientHttpRequest(request.method(), request.url());
        request.writeTo(mock, ExchangeStrategies.withDefaults()).block();
        return mock.getBodyAsString().block();
    }

    private static void assertBffError(Mono<?> mono, HttpStatus status, int code, String message, boolean expired) {
        StepVerifier.create(mono)
            .expectErrorSatisfies(error -> {
                assertThat(error).isInstanceOf(BffException.class);
                BffException bffError = (BffException) error;
                assertThat(bffError.getStatus()).isEqualTo(status);
                assertThat(bffError.getCode()).isEqualTo(code);
                assertThat(bffError.getMessage()).isEqualTo(message);
                assertThat(bffError.isSessionExpired()).isEqualTo(expired);
            })
            .verify();
    }

    private static BffDtos.SasAuthorizationCodeRequest authorizationRequest() {
        return new BffDtos.SasAuthorizationCodeRequest(
            "platform", "admin", "secret", "lucidx-bff", "client-secret",
            "http://localhost:3001/bff/callback", "openid profile api",
            "state", "nonce", "challenge", "S256");
    }

    @Test
    @DisplayName("内部令牌被拒绝：报服务不可用而不是凭证错误")
    void internalTokenRejectionShouldBeReportedAsServiceUnavailable() {
        BffAuthClient client = client(HttpStatus.UNAUTHORIZED,
            "{\"code\":401,\"msg\":\"内部认证失败\",\"success\":false}");

        assertBffError(client.issueCode(authorizationRequest()), HttpStatus.SERVICE_UNAVAILABLE, 1005,
            "登录服务暂不可用，请稍后重试", false);
    }

    @Test
    @DisplayName("OIDC start：携带内部令牌、租户与 PKCE 参数调用内部端点并返回授权地址")
    void oidcStartShouldPostInternalRequestAndReturnUrl() throws Exception {
        AtomicReference<ClientRequest> captured = new AtomicReference<>();
        BffAuthClient client = client(request -> Mono.just(json(HttpStatus.OK,
                "{\"code\":0,\"msg\":\"ok\",\"success\":true,\"data\":\"https://idp.example.com/authorize?state=s\"}")),
            captured);

        StepVerifier.create(client.oidcStart(new BffDtos.OidcStart("acme", "state-1", "nonce-1", "challenge-1")))
            .expectNext("https://idp.example.com/authorize?state=s")
            .verifyComplete();

        ClientRequest request = captured.get();
        assertThat(request.method()).isEqualTo(HttpMethod.POST);
        assertThat(request.url().getPath()).isEqualTo("/internal/bff/oidc/start");
        assertThat(request.headers().getFirst("X-Lx-Internal-Token")).isEqualTo(INTERNAL_TOKEN);
        JsonNode body = new ObjectMapper().readTree(body(request));
        assertThat(body.get("tenantCode").asText()).isEqualTo("acme");
        assertThat(body.get("state").asText()).isEqualTo("state-1");
        assertThat(body.get("nonce").asText()).isEqualTo("nonce-1");
        assertThat(body.get("challenge").asText()).isEqualTo("challenge-1");
    }

    @Test
    @DisplayName("OIDC callback：提交上游授权码、verifier、nonce 与本地授权请求并返回本地授权码")
    void oidcCallbackShouldPostInternalRequestAndReturnLocalCode() throws Exception {
        AtomicReference<ClientRequest> captured = new AtomicReference<>();
        BffAuthClient client = client(request -> Mono.just(json(HttpStatus.OK,
                "{\"code\":0,\"msg\":\"ok\",\"success\":true,\"data\":{\"code\":\"local-code\","
                    + "\"redirectUri\":\"http://localhost:3001/bff/callback\",\"username\":\"alice\"}}")),
            captured);
        var local = authorizationRequest();

        StepVerifier.create(client.oidcCallback(
                new BffDtos.OidcCallback(local, "up-code", "verifier-1", "nonce-1")))
            .assertNext(result -> {
                assertThat(result.code()).isEqualTo("local-code");
                assertThat(result.username()).isEqualTo("alice");
            })
            .verifyComplete();

        ClientRequest request = captured.get();
        assertThat(request.url().getPath()).isEqualTo("/internal/bff/oidc/callback");
        assertThat(request.headers().getFirst("X-Lx-Internal-Token")).isEqualTo(INTERNAL_TOKEN);
        JsonNode body = new ObjectMapper().readTree(body(request));
        assertThat(body.get("code").asText()).isEqualTo("up-code");
        assertThat(body.get("verifier").asText()).isEqualTo("verifier-1");
        assertThat(body.get("nonce").asText()).isEqualTo("nonce-1");
        assertThat(body.get("local").get("tenantCode").asText()).isEqualTo("platform");
        assertThat(body.get("local").get("codeChallenge").asText()).isEqualTo("challenge");
    }

    @Test
    @DisplayName("OIDC 内部业务错误：401 保留未绑定文案、400 保留参数文案、服务端错误转 503")
    void oidcInternalErrorsShouldPreserveBusinessMessages() {
        var callback = new BffDtos.OidcCallback(authorizationRequest(), "up-code", "verifier-1", "nonce-1");

        BffAuthClient unbound = client(HttpStatus.UNAUTHORIZED,
            "{\"code\":401,\"msg\":\"企业身份未绑定或用户不可用\",\"success\":false}");
        assertBffError(unbound.oidcCallback(callback), HttpStatus.UNAUTHORIZED, 401,
            "企业身份未绑定或用户不可用", false);

        BffAuthClient badRequest = client(HttpStatus.BAD_REQUEST,
            "{\"code\":1001,\"msg\":\"企业身份令牌无效\",\"success\":false}");
        assertBffError(badRequest.oidcCallback(callback), HttpStatus.BAD_REQUEST, 1001,
            "企业身份令牌无效", false);

        BffAuthClient badDefault = client(HttpStatus.BAD_REQUEST,
            "{\"code\":1001,\"msg\":\"\",\"success\":false}");
        assertBffError(badDefault.oidcStart(new BffDtos.OidcStart("acme", "s", "n", "c")),
            HttpStatus.BAD_REQUEST, 1001, "登录请求无效", false);

        BffAuthClient unavailable = client(HttpStatus.SERVICE_UNAVAILABLE,
            "{\"code\":1005,\"msg\":\"企业身份服务暂不可用\",\"success\":false}");
        assertBffError(unavailable.oidcCallback(callback), HttpStatus.SERVICE_UNAVAILABLE, 1005,
            "登录服务暂不可用，请稍后重试", false);

        BffAuthClient serverError = client(HttpStatus.INTERNAL_SERVER_ERROR,
            "{\"code\":5000,\"msg\":\"内部错误\",\"success\":false}");
        assertBffError(serverError.oidcCallback(callback), HttpStatus.SERVICE_UNAVAILABLE, 1005,
            "登录服务暂不可用，请稍后重试", false);
    }

    @Test
    @DisplayName("内部端点网络失败：502 服务连接失败")
    void internalNetworkFailureShouldBeBadGateway() {
        BffAuthClient client = client(Mono.error(new IllegalStateException("connection refused")), null);

        assertBffError(client.oidcStart(new BffDtos.OidcStart("acme", "s", "n", "c")),
            HttpStatus.BAD_GATEWAY, 1005, "登录服务连接失败，请稍后重试", false);
    }

    @Test
    @DisplayName("成功响应包 data 为空或失败时按错误码映射，不返回伪成功")
    void unsuccessfulEnvelopeShouldMapToError() {
        BffAuthClient unauthorized = client(HttpStatus.OK,
            "{\"code\":401,\"msg\":\"\",\"success\":false,\"data\":null}");
        assertBffError(unauthorized.oidcStart(new BffDtos.OidcStart("acme", "s", "n", "c")),
            HttpStatus.UNAUTHORIZED, 401, "租户编码、用户名或密码不正确", false);

        BffAuthClient missingData = client(HttpStatus.OK,
            "{\"code\":0,\"msg\":\"ok\",\"success\":true,\"data\":null}");
        assertBffError(missingData.oidcStart(new BffDtos.OidcStart("acme", "s", "n", "c")),
            HttpStatus.SERVICE_UNAVAILABLE, 1005, "登录服务暂不可用，请稍后重试", false);
    }

    @Test
    @DisplayName("授权码换取失败：invalid_grant 映射 401 通用文案，服务端错误映射 503")
    void exchangeCodeErrorsShouldBeMappedSafely() {
        BffAuthClient invalid = client(HttpStatus.BAD_REQUEST,
            "{\"error\":\"invalid_grant\",\"error_description\":\"内部细节\"}");
        assertBffError(invalid.exchangeCode("code", "verifier"), HttpStatus.UNAUTHORIZED, 401,
            "租户编码、用户名或密码不正确", false);

        BffAuthClient server = client(HttpStatus.BAD_REQUEST,
            "{\"error\":\"invalid_client\",\"error_description\":\"bad client\"}");
        assertBffError(server.exchangeCode("code", "verifier"), HttpStatus.SERVICE_UNAVAILABLE, 1005,
            "登录服务暂不可用，请稍后重试", false);

        BffAuthClient unavailable = client(Mono.error(new IllegalStateException("down")), null);
        assertBffError(unavailable.exchangeCode("code", "verifier"), HttpStatus.BAD_GATEWAY, 1005,
            "登录服务连接失败，请稍后重试", false);
    }

    @Test
    @DisplayName("换码与刷新成功解析令牌响应")
    void tokenEndpointsShouldParseTokenResponse() {
        AtomicReference<ClientRequest> captured = new AtomicReference<>();
        BffAuthClient client = client(request -> Mono.just(json(HttpStatus.OK,
                "{\"access_token\":\"at\",\"refresh_token\":\"rt\",\"expires_in\":7200,"
                    + "\"scope\":\"openid profile api\",\"id_token\":null}")),
            captured);

        StepVerifier.create(client.exchangeCode("code", "verifier"))
            .assertNext(tokens -> {
                assertThat(tokens.access_token()).isEqualTo("at");
                assertThat(tokens.refresh_token()).isEqualTo("rt");
                assertThat(tokens.expires_in()).isEqualTo(7200);
                assertThat(tokens.scope()).isEqualTo("openid profile api");
            })
            .verifyComplete();
        assertThat(captured.get().url().getPath()).isEqualTo("/oauth2/token");
        assertThat(captured.get().headers().getFirst("Authorization")).startsWith("Basic ");
        assertThat(body(captured.get())).contains("grant_type=authorization_code")
            .contains("code=code").contains("code_verifier=verifier").contains("redirect_uri=");

        StepVerifier.create(client.refresh("rt"))
            .assertNext(tokens -> assertThat(tokens.access_token()).isEqualTo("at"))
            .verifyComplete();
        assertThat(body(captured.get())).contains("grant_type=refresh_token").contains("refresh_token=rt");
    }

    @Test
    @DisplayName("刷新失败：401 标记会话过期，invalid_grant 同样映射会话过期")
    void refreshFailureShouldMarkSessionExpired() {
        BffAuthClient invalid = client(HttpStatus.BAD_REQUEST, "{\"error\":\"invalid_grant\"}");
        assertBffError(invalid.refresh("rt"), HttpStatus.UNAUTHORIZED, 401,
            "登录状态已失效，请重新登录", true);

        BffAuthClient envelope = client(HttpStatus.UNAUTHORIZED,
            "{\"code\":401,\"msg\":\"something\",\"success\":false}");
        assertBffError(envelope.refresh("rt"), HttpStatus.UNAUTHORIZED, 401,
            "登录状态已失效，请重新登录", true);
    }

    @Test
    @DisplayName("吊销刷新令牌：空令牌不请求；有效令牌提交 token 与提示参数")
    void revokeShouldIgnoreBlankTokenAndPostForm() {
        AtomicReference<ClientRequest> captured = new AtomicReference<>();
        BffAuthClient client = client(request -> Mono.just(ClientResponse.create(HttpStatus.OK).build()), captured);

        StepVerifier.create(client.revokeRefreshToken(null)).verifyComplete();
        StepVerifier.create(client.revokeRefreshToken("  ")).verifyComplete();
        assertThat(captured.get()).isNull();

        StepVerifier.create(client.revokeRefreshToken("refresh-1")).verifyComplete();
        assertThat(captured.get().url().getPath()).isEqualTo("/oauth2/revoke");
        assertThat(body(captured.get())).contains("token=refresh-1").contains("token_type_hint=refresh_token");
    }
}
