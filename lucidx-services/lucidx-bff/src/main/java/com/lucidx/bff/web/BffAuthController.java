package com.lucidx.bff.web;

import com.lucidx.bff.auth.*;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Instant;

@RestController
@RequestMapping("/bff/auth")
public class BffAuthController {

    private final BffAuthService authService;
    private final BffSessionService sessionService;
    private final BffRateLimiter rateLimiter;
    private final BffRequestService requestService;
    private final BffAuditLogger auditLogger;
    private final LxBffProperties properties;

    public BffAuthController(BffAuthService authService,
                             BffSessionService sessionService,
                             BffRateLimiter rateLimiter,
                             BffRequestService requestService,
                             BffAuditLogger auditLogger,
                             LxBffProperties properties) {
        this.authService = authService;
        this.sessionService = sessionService;
        this.rateLimiter = rateLimiter;
        this.requestService = requestService;
        this.auditLogger = auditLogger;
        this.properties = properties;
    }

    @GetMapping("/csrf")
    public Mono<ResponseEntity<R<BffDtos.CsrfResponse>>> csrf(ServerWebExchange exchange) {
        String token = BffTokens.randomToken();
        return Mono.just(ResponseEntity.ok()
                .header("Set-Cookie", BffCookies.csrfCookie(properties, token).toString())
                .header("Cache-Control", "no-store")
                .body(R.ok(new BffDtos.CsrfResponse(token))));
    }

    @PostMapping("/login")
    public Mono<ResponseEntity<R<BffDtos.LoginResponse>>> login(
            @RequestBody BffDtos.LoginRequest request,
            ServerWebExchange exchange) {
        validateLoginRequest(request);
        requestService.requirePreAuthCsrf(exchange);
        if (requestService.crossSite(exchange)) {
            throw new BffException(HttpStatus.FORBIDDEN, 403, "请求来源不受信任");
        }

        String ip = requestService.clientIp(exchange);
        String tenantCode = requestService.normalizeTenantCode(request.tenantCode());
        String username = request.username().trim();
        String userAgent = exchange.getRequest().getHeaders().getFirst("User-Agent");
        String traceId = exchange.getRequest().getHeaders().getFirst("X-Lx-Trace-Id");

        return rateLimiter.check(ip, tenantCode, username)
                .flatMap(decision -> {
                    if (!decision.permitted()) {
                        return Mono.error(new BffException(HttpStatus.TOO_MANY_REQUESTS, 429,
                                "尝试过于频繁，请稍后重试",
                                requestService.retryAfter(decision.retryAfterSeconds()), false));
                    }
                    BffDtos.LoginRequest normalized = new BffDtos.LoginRequest(
                            tenantCode, username, request.password(), request.rememberIdentity());
                    return authService.login(normalized)
                            .flatMap(result -> rateLimiter.resetAccount(tenantCode,username)
                                    .then(auditLogger.persist("LOGIN",Long.valueOf(result.session().getTenantId()),tenantCode,username,
                                            result.session().getUserId(),ip,userAgent,"SUCCESS",traceId))
                                    .thenReturn(responseWithSession(result,exchange))
                                    .onErrorResume(error -> authService.discardSession(result.sessionId()).then(Mono.error(error))))
                            .onErrorResume(error -> {
                                if (error instanceof BffException bffException
                                        && bffException.getStatus() == HttpStatus.UNAUTHORIZED) {
                                    return rateLimiter.recordFailure(ip, tenantCode, username)
                                            .flatMap(afterFailure -> {
                                                if (!afterFailure.permitted()) {
                                                    return Mono.error(new BffException(HttpStatus.TOO_MANY_REQUESTS, 429,
                                                            "尝试过于频繁，请稍后重试",
                                                            requestService.retryAfter(afterFailure.retryAfterSeconds()), false));
                                                }
                                                return Mono.error(error);
                                            });
                                }
                                return Mono.error(error);
                            });
                })
                .doOnSuccess(response -> auditLogger.record("LOGIN", tenantCode, username,
                        response.getBody() == null ? null : response.getBody().data().profile().userId(),
                        ip, userAgent, "SUCCESS", traceId))
                .doOnError(error -> auditLogger.record("LOGIN", tenantCode, username, null, ip, userAgent,
                        error instanceof BffException && ((BffException) error).getStatus() == HttpStatus.UNAUTHORIZED
                                ? "INVALID_CREDENTIALS" : "ERROR", traceId))
                .onErrorResume(error -> auditLogger.persist("LOGIN",null,tenantCode,username,null,ip,userAgent,
                        error instanceof BffException bff && bff.getStatus()==HttpStatus.UNAUTHORIZED ? "INVALID_CREDENTIALS"
                                : error instanceof BffException bff && bff.getStatus()==HttpStatus.TOO_MANY_REQUESTS ? "RATE_LIMITED" : "ERROR",traceId)
                        .then(Mono.error(error)));
    }

    @GetMapping("/session")
    public Mono<ResponseEntity<R<BffDtos.SessionResponse>>> session(ServerWebExchange exchange) {
        String sessionId = BffCookies.sessionId(exchange, properties);
        return authService.requireSession(sessionId)
                .map(handle -> ResponseEntity.ok()
                        .header("Cache-Control", "no-store")
                        .body(R.ok(toSessionResponse(handle.session()))));
    }

    @PostMapping("/refresh")
    public Mono<ResponseEntity<R<BffDtos.SessionResponse>>> refresh(ServerWebExchange exchange) {
        String sessionId = BffCookies.sessionId(exchange, properties);
        return authService.requireSession(sessionId)
                .flatMap(handle -> {
                    requestService.requireCsrf(exchange, handle.session().getCsrfToken());
                    return authService.refreshIfNeeded(sessionId);
                })
                .map(handle -> ResponseEntity.ok()
                        .header("Set-Cookie", BffCookies.sessionCookie(properties, handle.sessionId(),
                                handle.session().expiresIn(Instant.now(), properties.getIdleTimeout())).toString())
                        .header("Cache-Control", "no-store")
                        .body(R.ok(toSessionResponse(handle.session()))));
    }

    @PostMapping("/logout")
    public Mono<ResponseEntity<R<Void>>> logout(ServerWebExchange exchange) {
        String sessionId = BffCookies.sessionId(exchange, properties);
        return authService.requireSession(sessionId)
                .flatMap(handle -> {
                    requestService.requireCsrf(exchange, handle.session().getCsrfToken());
                    return authService.logout(sessionId);
                })
                .thenReturn(ResponseEntity.ok()
                        .header("Set-Cookie", BffCookies.clearSessionCookie(properties).toString())
                        .header("Set-Cookie", BffCookies.clearCsrfCookie(properties).toString())
                        .header("Cache-Control", "no-store")
                        .body(R.<Void>ok()));
    }

    private ResponseEntity<R<BffDtos.LoginResponse>> responseWithSession(
            BffAuthService.LoginResult result, ServerWebExchange exchange) {
        return ResponseEntity.ok()
                .header("Set-Cookie", BffCookies.sessionCookie(properties, result.sessionId(),
                        result.session().expiresIn(Instant.now(), properties.getIdleTimeout())).toString())
                .header("Set-Cookie", BffCookies.clearCsrfCookie(properties).toString())
                .header("Cache-Control", "no-store")
                .body(R.ok(new BffDtos.LoginResponse(
                        result.session().profile(),
                        result.session().getCsrfToken(),
                        result.session().expiresIn(Instant.now(), properties.getIdleTimeout()))));
    }

    private BffDtos.SessionResponse toSessionResponse(BffSession session) {
        return new BffDtos.SessionResponse(
                session.profile(),
                session.getCsrfToken(),
                session.expiresIn(Instant.now(), properties.getIdleTimeout()));
    }

    private void validateLoginRequest(BffDtos.LoginRequest request) {
        if (request == null
                || request.tenantCode() == null || request.tenantCode().isBlank()
                || request.username() == null || request.username().isBlank()
                || request.password() == null || request.password().isBlank()) {
            throw new BffException(HttpStatus.BAD_REQUEST, 1001, "请完整填写租户编码、用户名和密码");
        }
        if (request.tenantCode().length() > 64 || request.username().length() > 64 || request.password().length() > 256) {
            throw new BffException(HttpStatus.BAD_REQUEST, 1001, "输入内容超出允许长度");
        }
    }
}
