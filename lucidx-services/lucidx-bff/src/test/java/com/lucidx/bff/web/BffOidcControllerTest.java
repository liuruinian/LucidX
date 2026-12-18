package com.lucidx.bff.web;

import com.lucidx.bff.auth.*;
import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("BFF OIDC 登录入口与回调")
class BffOidcControllerTest {

    private static final String TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String COOKIE = "lx_oidc_transaction";

    private BffLoginTransactionStore transactions;
    private BffAuthClient client;
    private BffAuthService sessions;
    private BffRequestService requests;
    private BffAuditLogger audit;
    private BffOidcController controller;

    private static BffSession session() {
        Instant now = Instant.now();
        BffSession session = new BffSession();
        session.setSessionId("sid-1");
        session.setUserId("1001");
        session.setUsername("admin");
        session.setTenantId("1");
        session.setTenantCode("acme");
        session.setIsolation("ROW");
        session.setPermissions(List.of("*"));
        session.setRoles(List.of("ROLE_ADMIN"));
        session.setSessionVersion(1L);
        session.setAccessToken("access");
        session.setRefreshToken("refresh");
        session.setAccessExpiresAt(now.plus(Duration.ofHours(2)));
        session.setRefreshExpiresAt(now.plus(Duration.ofDays(7)));
        session.setCreatedAt(now);
        session.setLastSeenAt(now);
        session.setAbsoluteExpiresAt(now.plus(Duration.ofHours(12)));
        session.setCsrfToken("csrf");
        return session;
    }

    private static MockServerWebExchange startExchange() {
        return MockServerWebExchange.from(MockServerHttpRequest.post("/bff/auth/oidc/start")
            .header("User-Agent", "OIDC-Agent/1.0")
            .header("X-Lx-Trace-Id", TRACE)
            .build());
    }

    private static MockServerWebExchange callbackExchange(String tenant, String browserToken,
                                                          String state, String code, String error) {
        StringBuilder query = new StringBuilder();
        if (state != null) query.append("state=").append(state);
        if (code != null) query.append(query.isEmpty() ? "" : "&").append("code=").append(code);
        if (error != null) query.append(query.isEmpty() ? "" : "&").append("error=").append(error);
        MockServerHttpRequest.BaseBuilder<?> builder = MockServerHttpRequest
            .get("/bff/auth/oidc/callback/" + tenant + (query.isEmpty() ? "" : "?" + query))
            .header("User-Agent", "OIDC-Agent/1.0")
            .header("X-Lx-Trace-Id", TRACE);
        if (browserToken != null) {
            builder.cookie(new org.springframework.http.HttpCookie(COOKIE, browserToken));
        }
        return MockServerWebExchange.from(builder.build());
    }

    @BeforeEach
    void setUp() {
        transactions = mock(BffLoginTransactionStore.class);
        client = mock(BffAuthClient.class);
        sessions = mock(BffAuthService.class);
        requests = mock(BffRequestService.class);
        audit = mock(BffAuditLogger.class);
        LxBffProperties properties = new LxBffProperties();
        controller = new BffOidcController(transactions, client, sessions, requests, properties, audit);

        when(requests.crossSite(any())).thenReturn(false);
        when(requests.clientIp(any())).thenReturn("203.0.113.9");
        when(requests.normalizeTenantCode(anyString()))
            .thenAnswer(invocation -> invocation.<String>getArgument(0).trim().toLowerCase(java.util.Locale.ROOT));
        when(audit.persist(any(), any(), any(), any(), any(), any(), any(), any(), any()))
            .thenReturn(Mono.empty());
        when(transactions.saveOidc(anyString(), any())).thenReturn(Mono.empty());
        when(sessions.discardSession(anyString())).thenReturn(Mono.empty());
    }

    @Test
    @DisplayName("发起 OIDC：生成浏览器绑定事务、调用 Auth 获取上游地址并设置短时 HttpOnly Cookie")
    void startShouldCreateBrowserBoundTransactionAndRedirectToUpstream() {
        var startCaptor = ArgumentCaptor.forClass(BffDtos.OidcStart.class);
        var browserCaptor = ArgumentCaptor.forClass(String.class);
        var txCaptor = ArgumentCaptor.forClass(BffLoginTransactionStore.OidcTransaction.class);
        when(client.oidcStart(startCaptor.capture())).thenReturn(Mono.just("https://idp.example.com/authorize?state=s"));
        when(transactions.saveOidc(browserCaptor.capture(), txCaptor.capture())).thenReturn(Mono.empty());

        StepVerifier.create(controller.start(new BffOidcController.Tenant(" ACME "), startExchange()))
            .assertNext(response -> {
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody().isSuccess()).isTrue();
                assertThat(response.getBody().data()).isEqualTo("https://idp.example.com/authorize?state=s");
                String cookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
                assertThat(cookie)
                    .startsWith(COOKIE + "=" + browserCaptor.getValue())
                    .contains("Path=/bff/auth/oidc/callback")
                    .contains("HttpOnly")
                    .contains("SameSite=Lax")
                    .contains("Max-Age=300");
            })
            .verifyComplete();

        String browserToken = browserCaptor.getValue();
        var tx = txCaptor.getValue();
        assertThat(browserToken).hasSize(43);
        assertThat(tx.tenantCode()).isEqualTo("acme");
        assertThat(tx.state()).hasSize(43);
        assertThat(tx.nonce()).hasSize(43);
        assertThat(tx.verifier()).hasSize(43);
        assertThat(List.of(tx.state(), tx.nonce(), tx.verifier())).doesNotHaveDuplicates();
        BffDtos.OidcStart start = startCaptor.getValue();
        assertThat(start.tenantCode()).isEqualTo("acme");
        assertThat(start.state()).isEqualTo(tx.state());
        assertThat(start.nonce()).isEqualTo(tx.nonce());
        assertThat(start.challenge()).hasSize(43).isEqualTo(BffTokens.codeChallenge(tx.verifier()));
    }

    @Test
    @DisplayName("发起 OIDC：跨站请求 403、非法租户编码 400、上游失败不保存事务")
    void startShouldRejectCrossSiteBadTenantAndUpstreamFailure() {
        when(requests.crossSite(any())).thenReturn(true);
        assertThatThrownBy(() -> controller.start(new BffOidcController.Tenant("acme"), startExchange()))
            .isInstanceOf(BffException.class)
            .satisfies(error -> assertThat(((BffException) error).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verify(transactions, never()).saveOidc(anyString(), any());

        when(requests.crossSite(any())).thenReturn(false);
        assertThatThrownBy(() -> controller.start(new BffOidcController.Tenant("bad tenant"), startExchange()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("租户编码无效");
        assertThatThrownBy(() -> controller.start(new BffOidcController.Tenant("bad/tenant"), startExchange()))
            .isInstanceOf(IllegalArgumentException.class);

        when(client.oidcStart(any())).thenReturn(Mono.error(
            new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, "登录服务暂不可用，请稍后重试")));
        StepVerifier.create(controller.start(new BffOidcController.Tenant("acme"), startExchange()))
            .expectErrorSatisfies(error -> assertThat(((BffException) error).getStatus())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
            .verify();
        verify(transactions, never()).saveOidc(anyString(), any());
    }

    @Test
    @DisplayName("OIDC 回调成功：一次性事务校验通过后建立会话、审计成功并清除事务 Cookie")
    void callbackShouldEstablishSessionAndAuditSuccess() {
        String browser = BffTokens.randomToken();
        String state = BffTokens.randomToken();
        var tx = new BffLoginTransactionStore.OidcTransaction("acme", state, "nonce-1", "verifier-1");
        when(transactions.consumeOidc(browser)).thenReturn(Mono.just(tx));
        when(sessions.finishOidc(tx, "up-code")).thenReturn(Mono.just(new BffAuthService.LoginResult("sid-1", session())));
        ServerWebExchange exchange = callbackExchange("acme", browser, state, "up-code", null);

        StepVerifier.create(controller.callback("acme", state, "up-code", null, exchange))
            .assertNext(response -> {
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SEE_OTHER);
                assertThat(response.getHeaders().getLocation()).hasToString("/workspace");
                List<String> cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
                assertThat(cookies).anySatisfy(cookie -> assertThat(cookie)
                    .startsWith("lx_session=sid-1").contains("Path=/").contains("HttpOnly")
                    .contains("SameSite=Lax"));
                assertThat(cookies).anySatisfy(cookie -> assertThat(cookie)
                    .startsWith("lx_csrf=;").contains("Max-Age=0"));
                assertThat(cookies).anySatisfy(cookie -> assertThat(cookie)
                    .startsWith(COOKIE + "=;").contains("Max-Age=0"));
            })
            .verifyComplete();

        verify(audit).persist("OIDC_LOGIN", 1L, "acme", "admin", "1001",
            "203.0.113.9", "OIDC-Agent/1.0", "SUCCESS", TRACE);
        verify(sessions, never()).discardSession(anyString());
    }

    @Test
    @DisplayName("OIDC 回调无效：缺失/重放事务、错租户、错 state、上游错误、缺失或超长 code 均失败关闭")
    void callbackShouldRejectInvalidRequestsAndReplayedTransactions() {
        String browser = BffTokens.randomToken();
        String state = BffTokens.randomToken();
        var tx = new BffLoginTransactionStore.OidcTransaction("acme", state, "nonce-1", "verifier-1");

        // 缺少 Cookie 或 Cookie 格式非法：不查询事务存储
        assertRejected(callbackExchange("acme", null, state, "code", null), "acme", "acme");
        verify(transactions, never()).consumeOidc(anyString());
        assertRejected(callbackExchange("acme", "short", state, "code", null), "acme", "acme");
        verify(transactions, never()).consumeOidc(anyString());

        when(transactions.consumeOidc(browser)).thenReturn(Mono.just(tx));
        // 错租户 / 错 state / 携带 error / 缺 code / 空 code / 超长 code
        assertRejected(callbackExchange("other", browser, state, "code", null), "other", "other");
        assertRejected(callbackExchange("acme", browser, "wrong-state", "code", null), "acme", "acme");
        assertRejected(callbackExchange("acme", browser, state, "code", "access_denied"), "acme", "acme");
        assertRejected(callbackExchange("acme", browser, state, null, null), "acme", "acme");
        assertRejected(callbackExchange("acme", browser, state, "   ", null), "acme", "acme");
        assertRejected(callbackExchange("acme", browser, state, "c".repeat(8193), null), "acme", "acme");

        // 事务已被消费（重放/过期）：返回空
        when(transactions.consumeOidc(browser)).thenReturn(Mono.empty());
        assertRejected(callbackExchange("acme", browser, state, "code", null), "acme", "acme");

        verify(sessions, never()).finishOidc(any(), anyString());
    }

    @Test
    @DisplayName("OIDC 未绑定身份或上游故障：会话不建立，审计失败回调")
    void callbackShouldAuditFailureWhenIdentityOrUpstreamFails() {
        String browser = BffTokens.randomToken();
        String state = BffTokens.randomToken();
        var tx = new BffLoginTransactionStore.OidcTransaction("acme", state, "nonce-1", "verifier-1");
        when(transactions.consumeOidc(browser)).thenReturn(Mono.just(tx));
        when(sessions.finishOidc(tx, "up-code")).thenReturn(Mono.error(
            new BffException(HttpStatus.UNAUTHORIZED, 401, "企业身份未绑定或用户不可用")));
        ServerWebExchange exchange = callbackExchange("acme", browser, state, "up-code", null);

        StepVerifier.create(controller.callback("acme", state, "up-code", null, exchange))
            .assertNext(response -> {
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SEE_OTHER);
                assertThat(response.getHeaders().getLocation()).hasToString("/login?reason=oidc");
                assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE))
                    .noneMatch(cookie -> cookie.startsWith("lx_session="));
            })
            .verifyComplete();

        verify(audit).persist("OIDC_LOGIN", null, "acme", null, null,
            "203.0.113.9", "OIDC-Agent/1.0", "ERROR", TRACE);
    }

    @Test
    @DisplayName("OIDC 成功审计入队失败：销毁已创建会话并拒绝回调")
    void callbackShouldDiscardSessionWhenSuccessAuditFails() {
        String browser = BffTokens.randomToken();
        String state = BffTokens.randomToken();
        var tx = new BffLoginTransactionStore.OidcTransaction("acme", state, "nonce-1", "verifier-1");
        when(transactions.consumeOidc(browser)).thenReturn(Mono.just(tx));
        when(sessions.finishOidc(tx, "up-code")).thenReturn(Mono.just(new BffAuthService.LoginResult("sid-1", session())));
        when(audit.persist(eq("OIDC_LOGIN"), eq(1L), eq("acme"), eq("admin"), eq("1001"), any(), any(),
            eq("SUCCESS"), eq(TRACE)))
            .thenReturn(Mono.error(new RuntimeException("audit down")));
        ServerWebExchange exchange = callbackExchange("acme", browser, state, "up-code", null);

        StepVerifier.create(controller.callback("acme", state, "up-code", null, exchange))
            .assertNext(response -> {
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SEE_OTHER);
                assertThat(response.getHeaders().getLocation()).hasToString("/login?reason=oidc");
                assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE))
                    .noneMatch(cookie -> cookie.startsWith("lx_session="));
            })
            .verifyComplete();

        verify(sessions).discardSession("sid-1");
        verify(audit).persist("OIDC_LOGIN", null, "acme", null, null,
            "203.0.113.9", "OIDC-Agent/1.0", "ERROR", TRACE);
    }

    private void assertRejected(ServerWebExchange exchange, String tenant, String auditTenant) {
        org.mockito.Mockito.clearInvocations(audit);
        // 失败分支审计使用回调路径中的租户编码
        StepVerifier.create(controller.callback(tenant, exchange.getRequest().getQueryParams().getFirst("state"),
                exchange.getRequest().getQueryParams().getFirst("code"),
                exchange.getRequest().getQueryParams().getFirst("error"), exchange))
            .assertNext(response -> {
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SEE_OTHER);
                assertThat(response.getHeaders().getLocation()).hasToString("/login?reason=oidc");
                assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE))
                    .noneMatch(cookie -> cookie.startsWith("lx_session="));
            })
            .verifyComplete();
        verify(audit).persist(eq("OIDC_LOGIN"), isNull(), eq(auditTenant), isNull(), isNull(),
            eq("203.0.113.9"), eq("OIDC-Agent/1.0"), eq("ERROR"), eq(TRACE));
    }
}
