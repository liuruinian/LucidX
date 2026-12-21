package com.lucidx.bff.web;

import com.lucidx.bff.auth.*;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("BFF 登录审计编排")
class BffAuthControllerTest {

    private static final String TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";

    private BffAuthService authService;
    private BffRateLimiter rateLimiter;
    private BffRequestService requestService;
    private BffAuditLogger auditLogger;
    private BffAuthController controller;
    private MockServerWebExchange exchange;

    private static BffSession session() {
        Instant now = Instant.now();
        BffSession session = new BffSession();
        session.setSessionId("sid");
        session.setUserId("1001");
        session.setUsername("admin");
        session.setTenantId("1");
        session.setTenantCode("platform");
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

    @Test
    void browserResponsesRepresentLongsAsText() {
        var mapper = new tools.jackson.databind.json.JsonMapper();
        var session = session();
        session.setSessionVersion(Long.MAX_VALUE);
        for (Object response : List.of(new BffDtos.LoginResponse(session.profile(), "csrf", 3600L),
                new BffDtos.SessionResponse(session.profile(), "csrf", 3600L))) {
            var tree = mapper.readTree(mapper.writeValueAsString(response));
            assertThat(tree.at("/profile/sessionVersion").isString()).isTrue();
            assertThat(tree.at("/profile/sessionVersion").asString()).isEqualTo(Long.toString(Long.MAX_VALUE));
            assertThat(tree.get("expiresIn").isString()).isTrue();
        }
    }

    @BeforeEach
    void setUp() {
        authService = mock(BffAuthService.class);
        BffSessionService sessionService = mock(BffSessionService.class);
        rateLimiter = mock(BffRateLimiter.class);
        requestService = mock(BffRequestService.class);
        auditLogger = mock(BffAuditLogger.class);
        LxBffProperties properties = new LxBffProperties();
        controller = new BffAuthController(authService, sessionService, rateLimiter,
            requestService, auditLogger, properties);
        exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/bff/auth/login")
            .header("User-Agent", "AuditAgent/1.0")
            .header("X-Lx-Trace-Id", TRACE)
            .build());
        when(requestService.crossSite(exchange)).thenReturn(false);
        when(requestService.clientIp(exchange)).thenReturn("203.0.113.9");
        when(requestService.normalizeTenantCode(anyString())).thenReturn("platform");
        when(requestService.retryAfter(anyLong())).thenReturn(Duration.ofSeconds(30));
        when(auditLogger.persist(any(), any(), any(), any(), any(), any(), any(), any(), any()))
            .thenReturn(Mono.empty());
        when(rateLimiter.resetAccount("platform", "admin")).thenReturn(Mono.just(true));
        when(rateLimiter.check("203.0.113.9", "platform", "admin"))
            .thenReturn(Mono.just(BffRateLimiter.Decision.allowed()));
        when(rateLimiter.recordFailure("203.0.113.9", "platform", "admin"))
            .thenReturn(Mono.just(BffRateLimiter.Decision.allowed()));
        when(authService.discardSession(anyString())).thenReturn(Mono.empty());
    }

    @Test
    @DisplayName("登录成功：先入审计队列再返回会话，成功事件不含明文账号和 IP")
    void loginShouldPersistAuditBeforeReturningSession() {
        when(authService.login(any())).thenReturn(Mono.just(new BffAuthService.LoginResult("sid", session())));

        StepVerifier.create(controller.login(new BffDtos.LoginRequest(" platform ", " admin ", "Passw0rd!", false), exchange))
            .assertNext(response -> {
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isNotNull();
                assertThat(response.getBody().data().profile().userId()).isEqualTo("1001");
                assertThat(response.getHeaders().getFirst("Cache-Control")).isEqualTo("no-store");
            })
            .verifyComplete();

        verify(rateLimiter).resetAccount("platform", "admin");
        verify(auditLogger).persist("LOGIN", 1L, "platform", "admin", "1001",
            "203.0.113.9", "AuditAgent/1.0", "SUCCESS", TRACE);
        verify(auditLogger).record("LOGIN", "platform", "admin", "1001",
            "203.0.113.9", "AuditAgent/1.0", "SUCCESS", TRACE);
    }

    @Test
    @DisplayName("审计持久化失败：销毁已建会话并拒绝登录，不返回可用会话")
    void auditFailureShouldDiscardSessionAndFailLogin() {
        when(authService.login(any())).thenReturn(Mono.just(new BffAuthService.LoginResult("sid", session())));
        ServiceException auditDown = new ServiceException(5000, "审计源不可用");
        when(auditLogger.persist(any(), any(), any(), any(), any(), any(), any(), any(), any()))
            .thenReturn(Mono.error(auditDown));

        StepVerifier.create(controller.login(new BffDtos.LoginRequest("platform", "admin", "Passw0rd!", false), exchange))
            .expectErrorSatisfies(error -> assertThat(error).isInstanceOf(ServiceException.class))
            .verify();

        verify(authService).discardSession("sid");
        ArgumentCaptor<String> results = ArgumentCaptor.forClass(String.class);
        verify(auditLogger, org.mockito.Mockito.atLeastOnce()).persist(eq("LOGIN"), any(), eq("platform"),
            eq("admin"), any(), eq("203.0.113.9"), eq("AuditAgent/1.0"), results.capture(), eq(TRACE));
        assertThat(results.getAllValues()).contains("SUCCESS");
    }

    @Test
    @DisplayName("凭证错误：记录失败次数并持久化 INVALID_CREDENTIALS 事件，不返回会话")
    void invalidCredentialsShouldRecordFailureAndAudit() {
        when(authService.login(any())).thenReturn(Mono.error(
            new BffException(HttpStatus.UNAUTHORIZED, 401, "账号或密码错误", null, false)));

        StepVerifier.create(controller.login(new BffDtos.LoginRequest("platform", "admin", "wrong", false), exchange))
            .expectErrorSatisfies(error -> {
                assertThat(error).isInstanceOf(BffException.class);
                assertThat(((BffException) error).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
            })
            .verify();

        verify(rateLimiter).recordFailure("203.0.113.9", "platform", "admin");
        verify(rateLimiter, never()).resetAccount(anyString(), anyString());
        verify(auditLogger).persist("LOGIN", null, "platform", "admin", null,
            "203.0.113.9", "AuditAgent/1.0", "INVALID_CREDENTIALS", TRACE);
    }

    @Test
    @DisplayName("限流拒绝：不调用认证服务，持久化 RATE_LIMITED 失败事件")
    void rateLimitShouldAuditWithoutCallingAuth() {
        when(rateLimiter.check("203.0.113.9", "platform", "admin"))
            .thenReturn(Mono.just(BffRateLimiter.Decision.blocked(30)));

        StepVerifier.create(controller.login(new BffDtos.LoginRequest("platform", "admin", "Passw0rd!", false), exchange))
            .expectErrorSatisfies(error -> {
                assertThat(error).isInstanceOf(BffException.class);
                assertThat(((BffException) error).getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
            })
            .verify();

        verify(authService, never()).login(any());
        verify(auditLogger).persist("LOGIN", null, "platform", "admin", null,
            "203.0.113.9", "AuditAgent/1.0", "RATE_LIMITED", TRACE);
    }
}
