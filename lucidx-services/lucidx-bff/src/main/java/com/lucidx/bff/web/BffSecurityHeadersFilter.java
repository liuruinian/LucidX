package com.lucidx.bff.web;

import com.lucidx.bff.config.LxBffProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
public class BffSecurityHeadersFilter implements WebFilter {

    private final LxBffProperties properties;

    public BffSecurityHeadersFilter(LxBffProperties properties) {
        this.properties = properties;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var headers = exchange.getResponse().getHeaders();
        headers.add("X-Content-Type-Options", "nosniff");
        headers.add("X-Frame-Options", "DENY");
        headers.add("Referrer-Policy", "no-referrer");
        headers.add("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        headers.add("Cross-Origin-Opener-Policy", "same-origin");
        headers.add("Cross-Origin-Embedder-Policy", "require-corp");
        headers.add("Cross-Origin-Resource-Policy", "same-origin");
        headers.add("Content-Security-Policy", "default-src 'self'; script-src 'self'; "
                + "style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; "
                + "connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'");
        if (properties.isCookieSecure()) {
            headers.add("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        }
        if (exchange.getRequest().getPath().value().startsWith("/bff/auth/")) {
            headers.add("Cache-Control", "no-store");
            headers.add("Pragma", "no-cache");
        }
        return chain.filter(exchange);
    }
}
