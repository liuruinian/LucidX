package com.lucidx.bff.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.bff.auth.*;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/bff/api/**")
public class BffProxyController {

    private static final Logger log = LoggerFactory.getLogger(BffProxyController.class);

    private static final List<String> HOP_BY_HOP = List.of(
            "connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
            "te", "trailer", "transfer-encoding", "upgrade", "host", "content-length",
            "authorization", "cookie", "set-cookie");

    private final BffAuthService authService;
    private final BffSessionService sessionService;
    private final BffRequestService requestService;
    private final WebClient gatewayWebClient;
    private final LxBffProperties properties;
    private final ObjectMapper objectMapper;

    public BffProxyController(BffAuthService authService,
                              BffSessionService sessionService,
                              BffRequestService requestService,
                              WebClient gatewayWebClient,
                              LxBffProperties properties,
                              ObjectMapper objectMapper) {
        this.authService = authService;
        this.sessionService = sessionService;
        this.requestService = requestService;
        this.gatewayWebClient = gatewayWebClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @RequestMapping
    public Mono<ResponseEntity<byte[]>> proxy(ServerWebExchange exchange) {
        String sessionId = BffCookies.sessionId(exchange, properties);
        return authService.refreshIfNeeded(sessionId)
                .flatMap(handle -> {
                    if (isUnsafe(exchange.getRequest().getMethod())) {
                        if (requestService.crossSite(exchange)) {
                            throw new BffException(HttpStatus.FORBIDDEN, 403, "请求来源不受信任");
                        }
                        requestService.requireCsrf(exchange, handle.session().getCsrfToken());
                    }
                    URI relative = UriComponentsBuilder.fromPath(resolveUpstreamPath(exchange))
                            .queryParams(exchange.getRequest().getQueryParams())
                            .build()
                            .toUri();
                    String upstreamBase = properties.getGateway().getBaseUrl().replaceAll("/+$", "");
                    URI uri = URI.create(upstreamBase + relative);
                    HttpHeaders headers = filteredRequestHeaders(exchange);
                    WebClient.RequestBodySpec request = gatewayWebClient.method(exchange.getRequest().getMethod())
                            .uri(uri)
                            .headers(requestHeaders -> requestHeaders.addAll(headers))
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + handle.session().getAccessToken());
                    if (exchange.getRequest().getMethod() != HttpMethod.GET
                            && exchange.getRequest().getMethod() != HttpMethod.HEAD) {
                        request.body((outputMessage, context) ->
                                outputMessage.writeWith(exchange.getRequest().getBody()));
                    }

                    return request.exchange()
                            .flatMap(response -> response.bodyToMono(byte[].class)
                                    .defaultIfEmpty(new byte[0])
                                    .flatMap(body -> toResponse(response, body, handle, sessionId, exchange)));
                });
    }

    private Mono<ResponseEntity<byte[]>> toResponse(ClientResponse response, byte[] body,
                                                     BffAuthService.SessionHandle handle,
                                                     String originalSessionId,
                                                     ServerWebExchange exchange) {
        HttpHeaders headers = new HttpHeaders();
        response.headers().asHttpHeaders().forEach((name, values) -> {
            if (!HOP_BY_HOP.contains(name.toLowerCase())) headers.put(name, values);
        });
        if (!handle.sessionId().equals(originalSessionId)) {
            headers.add(HttpHeaders.SET_COOKIE, BffCookies.sessionCookie(properties, handle.sessionId(),
                    handle.session().expiresIn(Instant.now(), properties.getIdleTimeout())).toString());
        }
        if (response.statusCode().equals(HttpStatus.UNAUTHORIZED)) {
            log.warn("业务代理上游未授权: path={}", exchange.getRequest().getPath().value());
            return sessionService.delete(handle.sessionId())
                    .then(Mono.fromSupplier(() -> {
                        try {
                            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                                    .header(HttpHeaders.SET_COOKIE, BffCookies.clearSessionCookie(properties).toString())
                                    .header(HttpHeaders.CONTENT_TYPE, "application/json;charset=UTF-8")
                                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                                    .header("X-Lx-Session-Expired", "true")
                                    .body(objectMapper.writeValueAsBytes(R.fail(401, "登录状态已失效，请重新登录")));
                        } catch (Exception error) {
                            throw new IllegalStateException(error);
                        }
                    }));
        }
        return Mono.just(ResponseEntity.status(response.statusCode()).headers(headers).body(body));
    }

    private String resolveUpstreamPath(ServerWebExchange exchange) {
        String path = exchange.getRequest().getPath().pathWithinApplication().value();
        String upstream = path.substring("/bff/api".length());
        if (upstream.isBlank()) upstream = "/";
        if (!(upstream.startsWith("/system/") || upstream.startsWith("/api/"))) {
            throw new BffException(HttpStatus.NOT_FOUND, 1002, "接口不存在");
        }
        return upstream;
    }

    private HttpHeaders filteredRequestHeaders(ServerWebExchange exchange) {
        HttpHeaders headers = new HttpHeaders();
        exchange.getRequest().getHeaders().forEach((name, values) -> {
            if (!HOP_BY_HOP.contains(name.toLowerCase())) headers.put(name, values);
        });
        return headers;
    }

    private boolean isUnsafe(HttpMethod method) {
        return method == HttpMethod.POST || method == HttpMethod.PUT || method == HttpMethod.PATCH
                || method == HttpMethod.DELETE;
    }
}
