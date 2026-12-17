package com.lucidx.bff.auth;

import com.lucidx.bff.config.LxBffProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.web.server.ServerWebExchange;

import java.time.Duration;

public final class BffCookies {

    private BffCookies() {
    }

    public static ResponseCookie sessionCookie(LxBffProperties properties, String sessionId, long expiresIn) {
        return baseCookie(properties, properties.getSessionCookieName(), sessionId, "/")
                .httpOnly(true)
                .maxAge(Duration.ofSeconds(Math.max(1, expiresIn)))
                .build();
    }

    public static ResponseCookie clearSessionCookie(LxBffProperties properties) {
        return baseCookie(properties, properties.getSessionCookieName(), "", "/")
                .httpOnly(true)
                .maxAge(Duration.ZERO)
                .build();
    }

    public static ResponseCookie csrfCookie(LxBffProperties properties, String token) {
        return baseCookie(properties, BffRequestService.CSRF_COOKIE, token, "/bff/auth")
                .httpOnly(false)
                .maxAge(Duration.ofMinutes(15))
                .build();
    }

    public static ResponseCookie clearCsrfCookie(LxBffProperties properties) {
        return baseCookie(properties, BffRequestService.CSRF_COOKIE, "", "/bff/auth")
                .httpOnly(false)
                .maxAge(Duration.ZERO)
                .build();
    }

    public static String sessionId(ServerWebExchange exchange, LxBffProperties properties) {
        var cookie = exchange.getRequest().getCookies().getFirst(properties.getSessionCookieName());
        return cookie == null ? null : cookie.getValue();
    }

    private static ResponseCookie.ResponseCookieBuilder baseCookie(
            LxBffProperties properties, String name, String value, String path) {
        return ResponseCookie.from(name, value)
                .path(path)
                .secure(properties.isCookieSecure())
                .sameSite("Lax");
    }
}
