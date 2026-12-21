package com.lucidx.bff.web;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

import com.lucidx.bff.auth.BffAuditLogger;
import com.lucidx.bff.auth.BffAuthClient;
import com.lucidx.bff.auth.BffAuthService;
import com.lucidx.bff.auth.BffCookies;
import com.lucidx.bff.auth.BffDtos;
import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.auth.BffLoginTransactionStore;
import com.lucidx.bff.auth.BffRequestService;
import com.lucidx.bff.auth.BffSession;
import com.lucidx.bff.auth.BffTokens;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import reactor.core.publisher.Mono;

import org.springframework.http.HttpCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;

@RestController
@RequestMapping("/bff/auth/oidc")
public class BffOidcController {
	private static final String COOKIE = "lx_oidc_transaction";
	private final BffLoginTransactionStore transactions;
	private final BffAuthClient client;
	private final BffAuthService sessions;
	private final BffRequestService requests;
	private final LxBffProperties properties;
	private final BffAuditLogger audit;

	public BffOidcController(BffLoginTransactionStore transactions, BffAuthClient client, BffAuthService sessions,
			BffRequestService requests, LxBffProperties properties, BffAuditLogger audit) {
		this.transactions = transactions;
		this.client = client;
		this.sessions = sessions;
		this.requests = requests;
		this.properties = properties;
		this.audit = audit;
	}

	@PostMapping("/start")
	public Mono<ResponseEntity<R<String>>> start(@RequestBody Tenant request, ServerWebExchange exchange) {
		this.requests.requirePreAuthCsrf(exchange);
		if (this.requests.crossSite(exchange)) {
			throw new BffException(HttpStatus.FORBIDDEN, 403, "请求来源不受信任");
		}
		String tenant = this.requests.normalizeTenantCode(request.tenantCode());
		if (!tenant.matches("[a-z0-9][a-z0-9_-]{0,63}")) {
			throw new IllegalArgumentException("租户编码无效");
		}
		String browserToken = BffTokens.randomToken();
		BffLoginTransactionStore.OidcTransaction tx = new BffLoginTransactionStore.OidcTransaction(tenant,
				BffTokens.randomToken(),
			BffTokens.randomToken(), BffTokens.randomToken());
		BffDtos.OidcStart start = new BffDtos.OidcStart(tenant, tx.state(), tx.nonce(),
				BffTokens.codeChallenge(tx.verifier()));
		return this.client.oidcStart(start).flatMap(url -> this.transactions.saveOidc(browserToken, tx)
			.thenReturn(ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(browserToken, Duration.ofMinutes(5)))
				.body(R.ok(url))));
	}

	@GetMapping("/callback/{tenant}")
	public Mono<ResponseEntity<Void>> callback(@PathVariable String tenant,
			@RequestParam(required = false) String state,
					@RequestParam(required = false) String code,
					@RequestParam(required = false) String error,
					ServerWebExchange exchange) {
		HttpCookie browser = exchange.getRequest().getCookies().getFirst(COOKIE);
		Mono<BffLoginTransactionStore.OidcTransaction> tx = browser == null || !browser.getValue()
				.matches("[A-Za-z0-9_-]{43}") ?
			Mono.<BffLoginTransactionStore.OidcTransaction>empty() : this.transactions.consumeOidc(browser.getValue());
		String ip = this.requests.clientIp(exchange);
		String ua = exchange.getRequest().getHeaders().getFirst("User-Agent");
		String traceId = exchange.getRequest().getHeaders().getFirst("X-Lx-Trace-Id");
		return tx.filter(transaction -> transaction.tenantCode().equals(tenant)
				&& BffTokens.constantTimeEquals(transaction.state(), state)
				&& error == null && code != null && !code.isBlank() && code.length() <= 8192)
			.flatMap(transaction -> this.sessions.finishOidc(transaction, code))
			.switchIfEmpty(Mono.error(new IllegalArgumentException("企业登录回调无效")))
			.flatMap(result -> {
				BffSession session = result.session();
				return this.audit.persist("OIDC_LOGIN", Long.valueOf(session.getTenantId()), tenant,
						session.getUsername(), session.getUserId(), ip, ua, "SUCCESS", traceId)
					.thenReturn(redirect("/workspace")
						.header(HttpHeaders.SET_COOKIE, BffCookies.sessionCookie(this.properties, result.sessionId(),
							session.expiresIn(Instant.now(), this.properties.getIdleTimeout())).toString())
						.header(HttpHeaders.SET_COOKIE, BffCookies.clearCsrfCookie(this.properties)
							.toString()).<Void>build())
					.onErrorResume(failure -> this.sessions.discardSession(result.sessionId())
						.then(Mono.error(failure)));
			})
			.onErrorResume(failure -> this.audit.persist("OIDC_LOGIN", null, tenant, null, null, ip,
				ua, "ERROR", traceId)
				.thenReturn(redirect("/login?reason=oidc").build()));
	}

	private ResponseEntity.BodyBuilder redirect(String path) {
		return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create(path))
			.header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO));
	}

	private String cookie(String value, Duration ttl) {
		return ResponseCookie.from(COOKIE, value).path("/bff/auth/oidc/callback").httpOnly(true)
			.secure(this.properties.isCookieSecure()).sameSite("Lax").maxAge(ttl).build().toString();
	}

	public record Tenant(String tenantCode) {
	}
}
