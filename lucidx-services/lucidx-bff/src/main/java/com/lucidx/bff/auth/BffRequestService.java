package com.lucidx.bff.auth;

import com.lucidx.bff.config.LxBffProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ServerWebExchange;

import java.time.Duration;

@Service
public class BffRequestService {

    public static final String CSRF_COOKIE = "lx_csrf";
    public static final String CSRF_HEADER = "X-CSRF-Token";

    private final LxBffProperties properties;

    public BffRequestService(LxBffProperties properties) {
        this.properties = properties;
    }

    public String clientIp(ServerWebExchange exchange) {
        var request = exchange.getRequest();
        return com.lucidx.common.core.net.ForwardedClient.address(request.getRemoteAddress(),
            request.getHeaders().get("X-Forwarded-For"), properties.getTrustedProxies(),
            io.netty.util.NetUtil::createInetAddressFromIpAddressString, "unknown");
    }

    public boolean crossSite(ServerWebExchange exchange) {
        String fetchSite = exchange.getRequest().getHeaders().getFirst("Sec-Fetch-Site");
        if ("cross-site".equalsIgnoreCase(fetchSite)) return true;
        String origin = exchange.getRequest().getHeaders().getFirst("Origin");
        if (origin == null || origin.isBlank()) return false;
        return properties.getAllowedOrigins().stream().noneMatch(origin::equals);
    }

    public void requireCsrf(ServerWebExchange exchange, String expectedToken) {
        String provided = exchange.getRequest().getHeaders().getFirst(CSRF_HEADER);
        if (!BffTokens.constantTimeEquals(expectedToken, provided)) {
            throw new BffException(HttpStatus.FORBIDDEN, 403, "CSRF 校验失败，请刷新页面后重试");
        }
    }

    public void requirePreAuthCsrf(ServerWebExchange exchange) {
        var cookie = exchange.getRequest().getCookies().getFirst(CSRF_COOKIE);
        if (cookie == null) {
            throw new BffException(HttpStatus.FORBIDDEN, 403, "登录会话已失效，请刷新页面后重试");
        }
        requireCsrf(exchange, cookie.getValue());
    }

    public String normalizeTenantCode(String value) {
        return value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public String maskUsername(String value) {
        if (value == null || value.isBlank()) return "-";
        String trimmed = value.trim();
        if (trimmed.length() <= 2) return trimmed.charAt(0) + "***";
        return trimmed.charAt(0) + "***" + trimmed.charAt(trimmed.length() - 1);
    }

    public Duration retryAfter(long seconds) {
        return Duration.ofSeconds(Math.max(1, seconds));
    }
}
