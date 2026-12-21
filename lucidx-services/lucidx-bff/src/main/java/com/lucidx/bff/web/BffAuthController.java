package com.lucidx.bff.web;

import java.time.Instant;

import com.lucidx.bff.auth.BffAuditLogger;
import com.lucidx.bff.auth.BffAuthService;
import com.lucidx.bff.auth.BffCookies;
import com.lucidx.bff.auth.BffDtos;
import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.auth.BffRateLimiter;
import com.lucidx.bff.auth.BffRequestService;
import com.lucidx.bff.auth.BffSession;
import com.lucidx.bff.auth.BffSessionService;
import com.lucidx.bff.auth.BffTokens;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import reactor.core.publisher.Mono;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;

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
			.header("Set-Cookie", BffCookies.csrfCookie(this.properties, token).toString())
			.header("Cache-Control", "no-store")
			.body(R.ok(new BffDtos.CsrfResponse(token))));
	}

	@PostMapping("/login")
	public Mono<ResponseEntity<R<BffDtos.LoginResponse>>> login(
		@RequestBody BffDtos.LoginRequest request,
		ServerWebExchange exchange) {
		validateLoginRequest(request);
		this.requestService.requirePreAuthCsrf(exchange);
		if (this.requestService.crossSite(exchange)) {
			throw new BffException(HttpStatus.FORBIDDEN, 403, "请求来源不受信任");
		}

		String ip = this.requestService.clientIp(exchange);
		String tenantCode = this.requestService.normalizeTenantCode(request.tenantCode());
		String username = request.username().trim();
		String userAgent = exchange.getRequest().getHeaders().getFirst("User-Agent");
		String traceId = exchange.getRequest().getHeaders().getFirst("X-Lx-Trace-Id");

		return this.rateLimiter.check(ip, tenantCode, username)
			.flatMap(decision -> {
				if (!decision.permitted()) {
					return Mono.error(new BffException(HttpStatus.TOO_MANY_REQUESTS, 429,
						"尝试过于频繁，请稍后重试",
						this.requestService.retryAfter(decision.retryAfterSeconds()), false));
				}
				BffDtos.LoginRequest normalized = new BffDtos.LoginRequest(
					tenantCode, username, request.password(), request.rememberIdentity());
				return this.authService.login(normalized)
					.flatMap(result -> this.rateLimiter.resetAccount(tenantCode, username)
						.then(this.auditLogger.persist("LOGIN", Long.valueOf(result.session().getTenantId()),
							tenantCode, username,
							result.session().getUserId(), ip, userAgent, "SUCCESS", traceId))
						.thenReturn(responseWithSession(result, exchange))
						.onErrorResume(error -> this.authService.discardSession(result.sessionId())
							.then(Mono.error(error))))
					.onErrorResume(error -> {
						if (error instanceof BffException bffException
							&& bffException.getStatus() == HttpStatus.UNAUTHORIZED) {
							return this.rateLimiter.recordFailure(ip, tenantCode, username)
								.flatMap(afterFailure -> {
									if (!afterFailure.permitted()) {
										return Mono.error(new BffException(HttpStatus.TOO_MANY_REQUESTS, 429,
											"尝试过于频繁，请稍后重试",
											this.requestService.retryAfter(afterFailure.retryAfterSeconds()), false));
									}
									return Mono.error(error);
								});
						}
						return Mono.error(error);
					});
			})
			.doOnSuccess(response -> this.auditLogger.record("LOGIN", tenantCode, username,
				response.getBody() == null ? null : response.getBody().data().profile().userId(),
				ip, userAgent, "SUCCESS", traceId))
			.doOnError(error -> this.auditLogger.record("LOGIN", tenantCode, username, null, ip, userAgent,
				error instanceof BffException && ((BffException) error).getStatus() == HttpStatus.UNAUTHORIZED
					? "INVALID_CREDENTIALS" : "ERROR", traceId))
			.onErrorResume(error -> this.auditLogger.persist("LOGIN", null, tenantCode, username, null, ip, userAgent,
					failureType(error), traceId)
				.then(Mono.error(error)));
	}

	private String failureType(Throwable error) {
		if (error instanceof BffException failure) {
			return switch (failure.getStatus()) {
				case UNAUTHORIZED -> "INVALID_CREDENTIALS";
				case TOO_MANY_REQUESTS -> "RATE_LIMITED";
				default -> "ERROR";
			};
		}
		return "ERROR";
	}

	@GetMapping("/session")
	public Mono<ResponseEntity<R<BffDtos.SessionResponse>>> session(ServerWebExchange exchange) {
		String sessionId = BffCookies.sessionId(exchange, this.properties);
		return this.authService.preview(sessionId)
			.map(handle -> {
				ResponseEntity.BodyBuilder response = ResponseEntity.ok().header("Cache-Control", "no-store");
				if (handle.renewed() || !handle.sessionId().equals(sessionId)) {
					long ttl = handle.response().expiresIn();
					ResponseCookie cookie = BffCookies.sessionCookie(this.properties, handle.sessionId(), ttl);
					response.header("Set-Cookie", cookie.toString());
				}
				return response.body(R.ok(handle.response()));
			});
	}

	@PostMapping("/refresh")
	public Mono<ResponseEntity<R<BffDtos.SessionResponse>>> refresh(ServerWebExchange exchange) {
		String sessionId = BffCookies.sessionId(exchange, this.properties);
		return this.authService.requireSession(sessionId)
			.flatMap(handle -> {
				this.requestService.requireCsrf(exchange, handle.session().getCsrfToken());
				return this.authService.refreshIfNeeded(handle);
			})
			.map(handle -> ResponseEntity.ok()
				.header("Set-Cookie", BffCookies.sessionCookie(this.properties, handle.sessionId(),
					handle.session().expiresIn(Instant.now(), this.properties.getIdleTimeout())).toString())
				.header("Cache-Control", "no-store")
				.body(R.ok(toSessionResponse(handle.session()))));
	}

	@PostMapping("/logout")
	public Mono<ResponseEntity<R<Void>>> logout(ServerWebExchange exchange) {
		String sessionId = BffCookies.sessionId(exchange, this.properties);
		return this.authService.requireSession(sessionId)
			.flatMap(handle -> {
				this.requestService.requireCsrf(exchange, handle.session().getCsrfToken());
				return this.authService.logout(sessionId);
			})
			.thenReturn(ResponseEntity.ok()
				.header("Set-Cookie", BffCookies.clearSessionCookie(this.properties).toString())
				.header("Set-Cookie", BffCookies.clearCsrfCookie(this.properties).toString())
				.header("Cache-Control", "no-store")
				.body(R.<Void>ok()));
	}

	private ResponseEntity<R<BffDtos.LoginResponse>> responseWithSession(
		BffAuthService.LoginResult result, ServerWebExchange exchange) {
		return ResponseEntity.ok()
			.header("Set-Cookie", BffCookies.sessionCookie(this.properties, result.sessionId(),
				result.session().expiresIn(Instant.now(), this.properties.getIdleTimeout())).toString())
			.header("Set-Cookie", BffCookies.clearCsrfCookie(this.properties).toString())
			.header("Cache-Control", "no-store")
			.body(R.ok(new BffDtos.LoginResponse(
				result.session().profile(),
				result.session().getCsrfToken(),
				result.session().expiresIn(Instant.now(), this.properties.getIdleTimeout()))));
	}

	private BffDtos.SessionResponse toSessionResponse(BffSession session) {
		return new BffDtos.SessionResponse(
			session.profile(),
			session.getCsrfToken(),
			session.expiresIn(Instant.now(), this.properties.getIdleTimeout()));
	}

	private void validateLoginRequest(BffDtos.LoginRequest request) {
		if (request == null
			|| request.tenantCode() == null || request.tenantCode().isBlank()
			|| request.username() == null || request.username().isBlank()
			|| request.password() == null || request.password().isBlank()) {
			throw new BffException(HttpStatus.BAD_REQUEST, 1001, "请完整填写租户编码、用户名和密码");
		}
		if (request.tenantCode().length() > 64 || request.username().length() > 64 ||
				request.password().length() > 256) {
			throw new BffException(HttpStatus.BAD_REQUEST, 1001, "输入内容超出允许长度");
		}
	}
}
