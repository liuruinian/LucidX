package com.lucidx.bff.auth;

import com.lucidx.bff.config.LxBffProperties;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class BffAuthService {

    private final BffAuthClient authClient;
    private final BffSessionService sessionService;
    private final BffLoginTransactionStore transactionStore;
    private final ReactiveJwtDecoder jwtDecoder;
    private final WebClient gatewayWebClient;
    private final LxBffProperties properties;
    private final BffAuditLogger auditLogger;

    public BffAuthService(BffAuthClient authClient,
                          BffSessionService sessionService,
                          BffLoginTransactionStore transactionStore,
                          ReactiveJwtDecoder jwtDecoder,
                          WebClient gatewayWebClient,
                          LxBffProperties properties,
                          BffAuditLogger auditLogger) {
        this.authClient = authClient;
        this.sessionService = sessionService;
        this.transactionStore = transactionStore;
        this.jwtDecoder = jwtDecoder;
        this.gatewayWebClient = gatewayWebClient;
        this.properties = properties;
        this.auditLogger = auditLogger;
    }

    public Mono<LoginResult> login(BffDtos.LoginRequest request) {
        String state = BffTokens.randomToken();
        String nonce = BffTokens.randomToken();
        String verifier = BffTokens.randomToken();
        String challenge = BffTokens.codeChallenge(verifier);
        String tenantCode = request.tenantCode() == null ? "" : request.tenantCode().trim().toLowerCase(java.util.Locale.ROOT);
        String username = request.username() == null ? "" : request.username().trim();

        BffDtos.SasAuthorizationCodeRequest codeRequest = new BffDtos.SasAuthorizationCodeRequest(
                tenantCode,
                username,
                request.password(),
                properties.getAuth().getClientId(),
                properties.getAuth().getClientSecret(),
                properties.getAuth().getRedirectUri(),
                properties.getAuth().getScope(),
                state,
                nonce,
                challenge,
                "S256");

        return transactionStore.save(state, verifier, nonce, tenantCode, username)
                .then(authClient.issueCode(codeRequest))
                .flatMap(code -> authClient.exchangeCode(code.code(), verifier)
                        .flatMap(tokens -> createSession(tokens, username)
                                .flatMap(session -> {
                                    String sessionId = BffTokens.randomToken();
                                    session.setSessionId(sessionId);
                                    session.setCsrfToken(BffTokens.randomToken());
                                    return sessionService.save(session)
                                            .thenReturn(new LoginResult(sessionId, session));
                                })))
                .doFinally(signal -> transactionStore.delete(state).subscribe());
    }

    public Mono<SessionHandle> requireSession(String sessionId) {
        return sessionService.touch(sessionId)
                .flatMap(session -> {
                    if (session.expired(Instant.now(), properties.getIdleTimeout())) {
                        return sessionExpired();
                    }
                    return Mono.just(new SessionHandle(sessionId, session));
                })
                .switchIfEmpty(Mono.defer(this::sessionExpired));
    }

    public Mono<SessionHandle> refreshIfNeeded(String sessionId) {
        return requireSession(sessionId)
                .flatMap(handle -> {
                    if (!handle.session().accessExpiring(Instant.now(), Duration.ofSeconds(60))) {
                        return Mono.just(handle);
                    }
                    return refreshInternal(handle.session());
                });
    }

    public Mono<Void> discardSession(String sessionId) { return sessionService.delete(sessionId); }

    public Mono<LogoutResult> logout(String sessionId) {
        return sessionService.load(sessionId)
                .flatMap(session -> authClient.revokeRefreshToken(session.getRefreshToken())
                        .onErrorResume(error -> {
                            auditLogger.record("LOGOUT_REVOKE", session.getTenantCode(), session.getUsername(),
                                    session.getUserId(), null, null, "ERROR", null);
                            return auditLogger.persist("LOGOUT_REVOKE",Long.valueOf(session.getTenantId()),session.getTenantCode(),session.getUsername(),
                                    session.getUserId(),null,null,"ERROR",null);
                        })
                        .then(blacklistAccessToken(session))
                        .then(sessionService.delete(session.getSessionId()))
                        .then(sessionService.delete(sessionId))
                        .then(auditLogger.persist("LOGOUT",Long.valueOf(session.getTenantId()),session.getTenantCode(),session.getUsername(),
                                session.getUserId(),null,null,"SUCCESS",null))
                        .thenReturn(new LogoutResult(true))
                        .onErrorResume(error -> sessionService.delete(session.getSessionId()).then(sessionService.delete(sessionId)).then(Mono.error(error))))
                .switchIfEmpty(Mono.fromSupplier(() -> new LogoutResult(false)));
    }

    private Mono<Void> blacklistAccessToken(BffSession session) {
        return gatewayWebClient.post()
                .uri("/api/auth/logout")
                .headers(headers -> headers.setBearerAuth(session.getAccessToken()))
                .retrieve()
                .toBodilessEntity()
                .then()
                .onErrorResume(error -> {
                    auditLogger.record("LOGOUT_REVOKE", session.getTenantCode(), session.getUsername(),
                            session.getUserId(), null, null, "ERROR", null);
                    return auditLogger.persist("LOGOUT_REVOKE",Long.valueOf(session.getTenantId()),session.getTenantCode(),session.getUsername(),
                            session.getUserId(),null,null,"ERROR",null);
                });
    }

    private Mono<SessionHandle> refreshInternal(BffSession oldSession) {
        String oldSessionId = oldSession.getSessionId();
        String lockToken = BffTokens.randomToken();
        return sessionService.tryLock(oldSessionId, lockToken)
                .flatMap(acquired -> {
                    if (!acquired) return awaitOtherRefresh(oldSessionId, 0);
                    Mono<SessionHandle> work = sessionService.load(oldSessionId)
                            .flatMap(latest -> {
                                if (!latest.accessExpiring(Instant.now(), Duration.ofSeconds(60))) {
                                    return Mono.just(new SessionHandle(oldSessionId, latest));
                                }
                                return authClient.refresh(latest.getRefreshToken())
                                        .flatMap(tokens -> jwtDecoder.decode(tokens.access_token())
                                                .flatMap(jwt -> {
                                                    applyTokens(latest, jwt, tokens);
                                                    String newSessionId = BffTokens.randomToken();
                                                    latest.setSessionId(newSessionId);
                                                    latest.setCsrfToken(BffTokens.randomToken());
                                                    return sessionService.save(latest)
                                                            .then(sessionService.saveAlias(oldSessionId, newSessionId))
                                                            .then(sessionService.delete(oldSessionId))
                                                            .thenReturn(new SessionHandle(newSessionId, latest));
                                                }))
                                        .flatMap(result -> auditLogger.persist("REFRESH",Long.valueOf(latest.getTenantId()),latest.getTenantCode(),latest.getUsername(),
                                                latest.getUserId(),null,null,"SUCCESS",null).thenReturn(result))
                                        .doOnSuccess(result -> auditLogger.record("REFRESH", latest.getTenantCode(),
                                                latest.getUsername(), latest.getUserId(), null, null, "SUCCESS", null))
                                        .doOnError(error -> auditLogger.record("REFRESH", latest.getTenantCode(),
                                                latest.getUsername(), latest.getUserId(), null, null, "ERROR", null))
                                        .onErrorResume(error -> auditLogger.persist("REFRESH",Long.valueOf(latest.getTenantId()),latest.getTenantCode(),latest.getUsername(),
                                                        latest.getUserId(),null,null,"ERROR",null).onErrorResume(auditError -> Mono.empty())
                                                .then(sessionService.delete(latest.getSessionId())).then(Mono.error(error)));
                            })
                            .switchIfEmpty(Mono.defer(this::sessionExpired));
                    return work.doFinally(signal -> sessionService.unlock(oldSessionId, lockToken).subscribe());
                });
    }

    private Mono<SessionHandle> awaitOtherRefresh(String sessionId, int attempt) {
        if (attempt >= 50) {
            return Mono.error(new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005,
                    "会话刷新超时，请稍后重试"));
        }
        return Mono.delay(Duration.ofMillis(100))
                .then(sessionService.load(sessionId))
                .flatMap(latest -> {
                    if (latest == null) return sessionExpired();
                    if (!latest.accessExpiring(Instant.now(), Duration.ofSeconds(60))) {
                        return Mono.just(new SessionHandle(sessionId, latest));
                    }
                    return awaitOtherRefresh(sessionId, attempt + 1);
                });
    }

    private Mono<BffSession> createSession(BffDtos.TokenResponse tokens, String username) {
        return jwtDecoder.decode(tokens.access_token()).flatMap(jwt -> {
            BffSession session = new BffSession();
            applyTokens(session, jwt, tokens);
            session.setUsername(username);
            Instant now = Instant.now();
            session.setCreatedAt(now);
            session.setLastSeenAt(now);
            session.setAbsoluteExpiresAt(now.plus(properties.getAbsoluteTimeout()));
            session.setRefreshExpiresAt(now.plus(Duration.ofDays(7)));
            return Mono.just(session);
        });
    }

    private void applyTokens(BffSession session, Jwt jwt, BffDtos.TokenResponse tokens) {
        session.setAccessToken(tokens.access_token());
        session.setRefreshToken(tokens.refresh_token() == null ? session.getRefreshToken() : tokens.refresh_token());
        session.setAccessExpiresAt(jwt.getExpiresAt());
        session.setUserId(jwt.getSubject());
        session.setTenantId(jwt.getClaimAsString("tenant_id"));
        session.setTenantCode(jwt.getClaimAsString("tenant_code"));
        session.setIsolation(jwt.getClaimAsString("isolation"));
        session.setPermissions(jwt.getClaimAsStringList("permissions") == null
                ? List.of() : jwt.getClaimAsStringList("permissions"));
        session.setRoles(jwt.getClaimAsStringList("roles") == null ? List.of() : jwt.getClaimAsStringList("roles"));
        Object version = jwt.getClaim("tsv");
        session.setSessionVersion(version instanceof Number number ? number.longValue() : 0L);
        session.setLastSeenAt(Instant.now());
    }

    private Mono<SessionHandle> sessionExpired() {
        return Mono.error(new BffException(HttpStatus.UNAUTHORIZED, 401,
                "登录状态已失效，请重新登录", null, true));
    }

    public record LoginResult(String sessionId, BffSession session) {
    }

    public record SessionHandle(String sessionId, BffSession session) {
    }

    public record LogoutResult(boolean revoked) {
    }
}
