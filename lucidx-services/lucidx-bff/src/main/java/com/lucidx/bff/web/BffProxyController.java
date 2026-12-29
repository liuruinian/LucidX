package com.lucidx.bff.web;

import java.net.URI;
import java.time.Instant;

import com.lucidx.bff.auth.BffAuthService;
import com.lucidx.bff.auth.BffCookies;
import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.auth.BffRequestService;
import com.lucidx.bff.auth.BffSessionService;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import com.lucidx.common.core.context.TraceContext;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@RequestMapping("/bff/api/**")
public class BffProxyController {
	private static final Logger log = LoggerFactory.getLogger(BffProxyController.class);

	private final BffAuthService authService;

	private final BffSessionService sessionService;

	private final BffRequestService requestService;

	private final WebClient gatewayWebClient;

	private final WebClient aiGatewayWebClient;

	private final LxBffProperties properties;

	private final ObjectMapper objectMapper;

	private final BffResponseWriter responses;

	public BffProxyController(
		BffAuthService authService,
		BffSessionService sessionService,
		BffRequestService requestService,
		WebClient gatewayWebClient,
		LxBffProperties properties,
		ObjectMapper objectMapper
	) {
		this(authService, sessionService, requestService, gatewayWebClient, gatewayWebClient, properties, objectMapper);
	}

	@Autowired
	public BffProxyController(
		BffAuthService authService,
		BffSessionService sessionService,
		BffRequestService requestService,
		@Qualifier("gatewayWebClient") WebClient gatewayWebClient,
		@Qualifier("aiGatewayWebClient") WebClient aiGatewayWebClient,
		LxBffProperties properties,
		ObjectMapper objectMapper
	) {
		this.authService = authService;
		this.sessionService = sessionService;
		this.requestService = requestService;
		this.gatewayWebClient = gatewayWebClient;
		this.aiGatewayWebClient = aiGatewayWebClient;
		this.properties = properties;
		this.objectMapper = objectMapper;
		this.responses = new BffResponseWriter(this.properties.getGateway().getMaxResponseBytes());
	}

	@RequestMapping
	public Mono<Void> proxy(ServerWebExchange exchange) {
		@Nullable String sessionId = BffCookies.sessionId(exchange, this.properties);
		HttpMethod method = exchange.getRequest().getMethod();
		boolean safe = method == HttpMethod.GET || method == HttpMethod.HEAD || method == HttpMethod.OPTIONS;
		if (!safe && this.requestService.crossSite(exchange)) {
			return Mono.error(new BffException(HttpStatus.FORBIDDEN, 403, "请求来源不受信任"));
		}
		return this.authService.requireProxySession(sessionId)
			.flatMap(handle -> {
				if (!safe) {
					// 本次请求携带的是轮换前的 CSRF。通过校验后才允许发起 OAuth 刷新。
					this.requestService.requireCsrf(exchange, handle.session().getCsrfToken());
				}
				return this.authService.refreshIfNeeded(handle);
			})
			.flatMap(handle -> forward(exchange, handle, sessionId));
	}

	private Mono<Void> forward(ServerWebExchange exchange, BffAuthService.SessionHandle handle,
			@Nullable String sessionId) {
		String tenant = handle.session().getTenantCode();
		if (TraceContext.isSafe(tenant)) {
			exchange.getAttributes().put(TraceContext.VERIFIED_TENANT_ATTRIBUTE, tenant);
		}

		ServerHttpRequest incoming = exchange.getRequest();
		HttpMethod method = incoming.getMethod();

		String path = UriComponentsBuilder.fromPath(resolveUpstreamPath(exchange)).build().toUri().toASCIIString();
		// 保留原始编码与重复参数的顺序，避免解码后把关键词中的 &、+ 等重新解释为分隔符。
		@Nullable String query = incoming.getURI().getRawQuery();
		String upstreamBase = this.properties.getGateway().getBaseUrl().replaceAll("/+$", "");
		URI target = URI.create(upstreamBase + path + (query == null ? "" : "?" + query));
		HttpHeaders headers = ProxyHeaders.copy(incoming.getHeaders());
		WebClient client = path.startsWith("/ai/") ? this.aiGatewayWebClient : this.gatewayWebClient;
		WebClient.RequestBodySpec request = client.method(method)
			.uri(target)
			.headers(outgoing -> outgoing.addAll(headers))
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + handle.session().getAccessToken());
		if (method != HttpMethod.GET && method != HttpMethod.HEAD) {
			request.body((output, context) -> output.writeWith(incoming.getBody()));
		}

		return request.exchangeToMono(upstream -> reply(upstream, handle, sessionId, exchange));
	}

	private Mono<Void> reply(
		ClientResponse upstream,
		BffAuthService.SessionHandle handle,
		@Nullable String originalSessionId,
		ServerWebExchange exchange
	) {
		if (upstream.statusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
			log.warn("业务代理上游未授权");
			return this.responses.cancelBody(upstream)
				.then(this.sessionService.delete(handle.sessionId()))
				.then(Mono.defer(() -> expire(exchange)));
		}

		HttpHeaders headers = ProxyHeaders.copy(upstream.headers().asHttpHeaders());
		boolean rotated = !handle.sessionId().equals(originalSessionId);
		if (rotated) {
			headers.set("X-Lx-Session-Rotated", "true");
		}
		if (rotated || handle.session().isRenewed()) {
			headers.setCacheControl("no-store");
			long ttl = handle.session().expiresIn(Instant.now(), this.properties.getIdleTimeout());
			ResponseCookie cookie = BffCookies.sessionCookie(this.properties,
				handle.sessionId(), ttl);
			headers.add(HttpHeaders.SET_COOKIE, cookie.toString());
		}
		boolean head = exchange.getRequest().getMethod() == HttpMethod.HEAD;
		return this.responses.write(upstream, exchange.getResponse(), headers, head);
	}

	private Mono<Void> expire(ServerWebExchange exchange) {
		ServerHttpResponse response = exchange.getResponse();
		response.setStatusCode(HttpStatus.UNAUTHORIZED);
		HttpHeaders headers = response.getHeaders();
		headers.set(HttpHeaders.SET_COOKIE, BffCookies.clearSessionCookie(this.properties).toString());
		headers.set(HttpHeaders.CONTENT_TYPE, "application/json;charset=UTF-8");
		headers.set(HttpHeaders.CACHE_CONTROL, "no-store");
		headers.set("X-Lx-Session-Expired", "true");
		try {
			byte[] body = this.objectMapper.writeValueAsBytes(
				R.fail(401, "登录状态已失效，请重新登录"));
			return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
		}
		catch (JacksonException failure) {
			return Mono.error(new IllegalStateException("会话失效响应序列化失败", failure));
		}
	}

	private String resolveUpstreamPath(ServerWebExchange exchange) {
		String path = exchange.getRequest().getPath().pathWithinApplication().value();
		String upstream = path.substring("/bff/api".length());
		if (!upstream.startsWith("/system/") && !upstream.startsWith("/api/") && !upstream.startsWith("/ai/")) {
			throw new BffException(HttpStatus.NOT_FOUND, 1002, "接口不存在");
		}
		return upstream;
	}
}
