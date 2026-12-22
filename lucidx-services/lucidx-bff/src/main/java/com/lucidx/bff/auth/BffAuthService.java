package com.lucidx.bff.auth;

import java.time.Duration;
import java.time.Instant;

import com.lucidx.bff.config.LxBffProperties;
import org.jspecify.annotations.Nullable;
import reactor.core.publisher.Mono;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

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
		String tenantCode = request.tenantCode() == null ? "" :
			request.tenantCode().trim().toLowerCase(java.util.Locale.ROOT);
		String username = request.username() == null ? "" : request.username().trim();

		BffDtos.SasAuthorizationCodeRequest codeRequest = new BffDtos.SasAuthorizationCodeRequest(
			tenantCode,
			username,
			request.password(),
			this.properties.getAuth().getClientId(),
			this.properties.getAuth().getClientSecret(),
			this.properties.getAuth().getRedirectUri(),
			this.properties.getAuth().getScope(),
			state,
			nonce,
			challenge,
			"S256");

		return Mono.usingWhen(
			this.transactionStore.save(state, verifier, nonce, tenantCode, username).thenReturn(state),
			ignored -> this.authClient.issueCode(codeRequest)
				.flatMap(code -> openSession(code.code(), verifier, username)),
			this.transactionStore::delete
		);
	}

	public Mono<LoginResult> finishOidc(BffLoginTransactionStore.OidcTransaction tx, String code) {
		String verifier = BffTokens.randomToken();
		LxBffProperties.Auth client = this.properties.getAuth();
		BffDtos.SasAuthorizationCodeRequest local = new BffDtos.SasAuthorizationCodeRequest(tx.tenantCode(), null, null,
			client.getClientId(), client.getClientSecret(), client.getRedirectUri(), client.getScope(),
			BffTokens.randomToken(), BffTokens.randomToken(), BffTokens.codeChallenge(verifier), "S256");
		return this.authClient.oidcCallback(new BffDtos.OidcCallback(local, code, tx.verifier(), tx.nonce()))
			.flatMap(result -> openSession(result.code(), verifier, result.username()));
	}

	private Mono<LoginResult> openSession(String code, String verifier, String username) {
		return this.authClient.exchangeCode(code, verifier)
			.flatMap(tokens -> createSession(tokens, username))
			.flatMap(session -> {
				String sessionId = BffTokens.randomToken();
				session.setSessionId(sessionId);
				session.setCsrfToken(BffTokens.randomToken());
				return this.sessionService.save(session).thenReturn(new LoginResult(sessionId, session));
			});
	}

	public Mono<SessionHandle> requireSession(@Nullable String sessionId) {
		return requireActive(this.sessionService.touch(sessionId));
	}

	/** 限业务转发使用。权限由下游校验，需要刷新时在租约内重新加载完整会话。 */
	public Mono<SessionHandle> requireProxySession(@Nullable String sessionId) {
		return requireActive(this.sessionService.bearer(sessionId));
	}

	public Mono<SessionPreview> preview(@Nullable String sessionId) {
		return requireActive(this.sessionService.profile(sessionId)).map(handle -> {
			BffSession session = handle.session();
			long ttl = session.expiresIn(Instant.now(), this.properties.getIdleTimeout());
			BffDtos.SessionResponse response = new BffDtos.SessionResponse(
				session.profile(), session.getCsrfToken(), ttl);
			return new SessionPreview(handle.sessionId(), session.isRenewed(), response);
		});
	}

	private Mono<SessionHandle> requireActive(Mono<BffSession> source) {
		return source.flatMap(session -> {
				if (session.expired(Instant.now(), this.properties.getIdleTimeout())) {
					return sessionExpired();
				}
				return Mono.just(new SessionHandle(session.getSessionId(), session));
			})
			.switchIfEmpty(Mono.defer(this::sessionExpired));
	}

	public Mono<SessionHandle> refreshIfNeeded(@Nullable String sessionId) {
		return requireSession(sessionId).flatMap(this::refreshIfNeeded);
	}

	public Mono<SessionHandle> refreshIfNeeded(SessionHandle handle) {
		if (!handle.session().accessExpiring(Instant.now(), Duration.ofSeconds(60))) {
			return Mono.just(handle);
		}
		return refreshInternal(handle.session());
	}

	public Mono<Void> discardSession(@Nullable String sessionId) {
		return this.sessionService.delete(sessionId);
	}

	public Mono<LogoutResult> logout(@Nullable String sessionId) {
		return this.sessionService.load(sessionId)
			.flatMap(session -> this.authClient.revokeRefreshToken(session.getRefreshToken())
				.onErrorResume(error -> {
					this.auditLogger.record("LOGOUT_REVOKE", session.getTenantCode(), session.getUsername(),
						session.getUserId(), null, null, "ERROR", null);
					return this.auditLogger.persist("LOGOUT_REVOKE", Long.valueOf(session.getTenantId()),
						session.getTenantCode(), session.getUsername(),
						session.getUserId(), null, null, "ERROR", null);
				})
				.then(blacklistAccessToken(session))
				.then(this.sessionService.delete(session.getSessionId()))
				.then(this.sessionService.delete(sessionId))
				.then(this.auditLogger.persist("LOGOUT", Long.valueOf(session.getTenantId()),
						session.getTenantCode(), session.getUsername(),
					session.getUserId(), null, null, "SUCCESS", null))
				.thenReturn(new LogoutResult(true))
				.onErrorResume(error -> this.sessionService.delete(session.getSessionId())
					.then(this.sessionService.delete(sessionId))
					.then(Mono.error(error))))
			.switchIfEmpty(Mono.fromSupplier(() -> new LogoutResult(false)));
	}

	private Mono<Void> blacklistAccessToken(BffSession session) {
		return this.gatewayWebClient.post()
			.uri("/api/auth/logout")
			.headers(headers -> headers.setBearerAuth(session.getAccessToken()))
			.retrieve()
			.toBodilessEntity()
			.then()
			.onErrorResume(error -> {
				this.auditLogger.record("LOGOUT_REVOKE", session.getTenantCode(), session.getUsername(),
					session.getUserId(), null, null, "ERROR", null);
				return this.auditLogger.persist("LOGOUT_REVOKE", Long.valueOf(session.getTenantId()),
						session.getTenantCode(), session.getUsername(),
					session.getUserId(), null, null, "ERROR", null);
			});
	}

	private Mono<SessionHandle> refreshInternal(BffSession oldSession) {
		String oldId = oldSession.getSessionId();
		String lockToken = BffTokens.randomToken();
		return this.sessionService.tryLock(oldId, lockToken)
			.flatMap(acquired -> {
				if (!acquired) {
					return awaitOtherRefresh(oldId, 0);
				}
				return Mono.usingWhen(
					Mono.just(lockToken),
					token -> refreshUnderLock(oldId, token),
					token -> this.sessionService.unlock(oldId, token)
				);
			});
	}

	private Mono<SessionHandle> refreshUnderLock(String oldId, String lockToken) {
		return this.sessionService.load(oldId)
			.switchIfEmpty(Mono.defer(this::sessionExpired))
			.flatMap(latest -> {
				if (!oldId.equals(latest.getSessionId()) ||
						!latest.accessExpiring(Instant.now(), Duration.ofSeconds(60))) {
					return Mono.just(new SessionHandle(latest.getSessionId(), latest));
				}
				return this.authClient.refresh(latest.getRefreshToken())
					.flatMap(tokens -> this.jwtDecoder.decode(tokens.access_token())
						.flatMap(jwt -> rotate(oldId, lockToken, latest, jwt, tokens)))
					.flatMap(result -> refreshAudit(latest, "SUCCESS").thenReturn(result))
					.onErrorResume(error -> failRefresh(latest, oldId, lockToken, error));
			});
	}

	private Mono<SessionHandle> rotate(
		String oldId,
		String lockToken,
		BffSession latest,
		Jwt jwt,
		BffDtos.TokenResponse tokens
	) {
		if (!latest.getUserId().equals(jwt.getSubject()) ||
				!latest.getTenantId().equals(jwt.getClaimAsString("tenant_id"))) {
			return sessionExpired();
		}
		applyTokens(latest, jwt, tokens);
		latest.setSessionId(BffSessionId.rotate(oldId));
		latest.setCsrfToken(BffTokens.randomToken());
		return this.sessionService.rotate(oldId, lockToken, latest)
			.flatMap(rotated -> {
				if (!rotated) {
					return sessionExpired();
				}
				return Mono.just(new SessionHandle(latest.getSessionId(), latest));
			});
	}

	private Mono<Void> refreshAudit(BffSession session, String outcome) {
		this.auditLogger.record("REFRESH", session.getTenantCode(), session.getUsername(),
			session.getUserId(), null, null, outcome, null);
		return this.auditLogger.persist(
			"REFRESH", Long.valueOf(session.getTenantId()),
					session.getTenantCode(), session.getUsername(),
			session.getUserId(), null, null, outcome, null
		);
	}

	private Mono<SessionHandle> failRefresh(BffSession latest, String oldId, String lockToken, Throwable error) {
		// 仅本次刷新仍持有租约时才可清理，避免迟到的错误删除已被其他请求轮换的新会话。
		Mono<Void> remove = this.sessionService.delete(oldId, lockToken);
		if (!oldId.equals(latest.getSessionId())) {
			remove = remove.then(this.sessionService.delete(latest.getSessionId(), lockToken));
		}
		return Mono.whenDelayError(refreshAudit(latest, "ERROR"), remove)
			.doOnError(failure -> failure.addSuppressed(error))
			.then(Mono.error(error));
	}

	private Mono<SessionHandle> awaitOtherRefresh(String sessionId, int attempt) {
		if (attempt >= 50) {
			return Mono.error(new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, "会话刷新超时，请稍后重试"));
		}
		return Mono.delay(Duration.ofMillis(100))
			.then(this.sessionService.load(sessionId))
			.switchIfEmpty(Mono.defer(this::sessionExpired))
			.flatMap(latest -> {
				if (!latest.accessExpiring(Instant.now(), Duration.ofSeconds(60))) {
					return Mono.just(new SessionHandle(latest.getSessionId(), latest));
				}
				return awaitOtherRefresh(sessionId, attempt + 1);
			});
	}

	private Mono<BffSession> createSession(BffDtos.TokenResponse tokens, String username) {
		return this.jwtDecoder.decode(tokens.access_token()).flatMap(jwt -> {
			BffSession session = new BffSession();
			applyTokens(session, jwt, tokens);
			session.setUsername(username);
			Instant now = Instant.now();
			session.setCreatedAt(now);
			session.setLastSeenAt(now);
			session.setAbsoluteExpiresAt(now.plus(this.properties.getAbsoluteTimeout()));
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
		session.setPermissions(jwt.getClaimAsStringList("permissions"));
		session.setRoles(jwt.getClaimAsStringList("roles"));
		Object version = jwt.getClaim("tsv");
		session.setSessionVersion(version instanceof Number number ? number.longValue() : 0L);
		session.setLastSeenAt(Instant.now());
	}

	private <T> Mono<T> sessionExpired() {
		return Mono.error(new BffException(HttpStatus.UNAUTHORIZED, 401,
			"登录状态已失效，请重新登录", null, true));
	}

	public record LoginResult(String sessionId, BffSession session) {

		@Override
		public String toString() {
			return "LoginResult[redacted]";
		}
	}

	public record SessionPreview(String sessionId, boolean renewed, BffDtos.SessionResponse response) {

		@Override
		public String toString() {
			return "SessionPreview[redacted]";
		}
	}

	public record SessionHandle(String sessionId, BffSession session) {

		@Override
		public String toString() {
			return "SessionHandle[redacted]";
		}
	}

	public record LogoutResult(boolean revoked) {
	}
}
