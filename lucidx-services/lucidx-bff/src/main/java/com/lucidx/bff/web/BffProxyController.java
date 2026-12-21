package com.lucidx.bff.web;
import java.net.URI;
import java.time.Instant;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

import com.lucidx.bff.auth.BffAuthService;
import com.lucidx.bff.auth.BffCookies;
import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.auth.BffRequestService;
import com.lucidx.bff.auth.BffSessionService;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;

@RestController
@RequestMapping("/bff/api/**")
public class BffProxyController {
    private static final Logger log = LoggerFactory.getLogger(BffProxyController.class);

    private final BffAuthService authService;

    private final BffSessionService sessionService;

    private final BffRequestService requestService;

    private final WebClient gatewayWebClient;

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
        this.authService = authService;
        this.sessionService = sessionService;
        this.requestService = requestService;
        this.gatewayWebClient = gatewayWebClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.responses = new BffResponseWriter(properties.getGateway().getMaxResponseBytes());
    }

    @RequestMapping
    public Mono<Void> proxy(ServerWebExchange exchange) {
        String sessionId = BffCookies.sessionId(exchange, properties);
        return authService.refreshIfNeeded(sessionId)
            .flatMap(handle -> forward(exchange, handle, sessionId));
    }

    private Mono<Void> forward(ServerWebExchange exchange, BffAuthService.SessionHandle handle, String sessionId) {
        var incoming = exchange.getRequest();
        var method = incoming.getMethod();
        if (method != HttpMethod.GET && method != HttpMethod.HEAD && method != HttpMethod.OPTIONS) {
            if (requestService.crossSite(exchange)) {
                throw new BffException(HttpStatus.FORBIDDEN, 403, "请求来源不受信任");
            }
            requestService.requireCsrf(exchange, handle.session().getCsrfToken());
        }

        URI relative = UriComponentsBuilder.fromPath(resolveUpstreamPath(exchange))
            .queryParams(incoming.getQueryParams())
            .build()
            .toUri();
        String upstreamBase = properties.getGateway().getBaseUrl().replaceAll("/+$", "");
        var headers = ProxyHeaders.copy(incoming.getHeaders());
        var request = gatewayWebClient.method(method)
            .uri(URI.create(upstreamBase + relative))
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
        String originalSessionId,
        ServerWebExchange exchange
    ) {
        if (upstream.statusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
            log.warn("业务代理上游未授权");
            return sessionService.delete(handle.sessionId())
                .then(Mono.defer(() -> expire(exchange)));
        }

        var headers = ProxyHeaders.copy(upstream.headers().asHttpHeaders());
        if (!handle.sessionId().equals(originalSessionId)) {
            long ttl = handle.session().expiresIn(Instant.now(), properties.getIdleTimeout());
            var cookie = BffCookies.sessionCookie(properties, handle.sessionId(), ttl);
            headers.add(HttpHeaders.SET_COOKIE, cookie.toString());
        }
        boolean head = exchange.getRequest().getMethod() == HttpMethod.HEAD;
        return responses.write(upstream, exchange.getResponse(), headers, head);
    }

    private Mono<Void> expire(ServerWebExchange exchange) {
        var response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        var headers = response.getHeaders();
        headers.set(HttpHeaders.SET_COOKIE, BffCookies.clearSessionCookie(properties).toString());
        headers.set(HttpHeaders.CONTENT_TYPE, "application/json;charset=UTF-8");
        headers.set(HttpHeaders.CACHE_CONTROL, "no-store");
        headers.set("X-Lx-Session-Expired", "true");
        try {
            byte[] body = objectMapper.writeValueAsBytes(R.fail(401, "登录状态已失效，请重新登录"));
            return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
        } catch (JsonProcessingException failure) {
            return Mono.error(new IllegalStateException("会话失效响应序列化失败", failure));
        }
    }

    private String resolveUpstreamPath(ServerWebExchange exchange) {
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
        String upstream = path.substring("/bff/api".length());
        if (!upstream.startsWith("/system/") && !upstream.startsWith("/api/")) {
            throw new BffException(HttpStatus.NOT_FOUND, 1002, "接口不存在");
        }
        return upstream;
    }
}
