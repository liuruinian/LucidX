package com.lucidx.gateway.auth;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 网关鉴权过滤器：验签、黑名单、内部路径封禁与缓存复用。
 */
@DisplayName("网关鉴权过滤器")
class LxGatewayAuthFilterTest {

    private static final List<String> PUBLIC_PATHS = List.of(
            "/oauth2/**", "/bff/**", "/login", "/actuator/health/**", "/error");

    private final AtomicBoolean chainInvoked = new AtomicBoolean(false);
    private final WebFilterChain chain = exchange -> {
        chainInvoked.set(true);
        return Mono.empty();
    };

    @Test
    @DisplayName("公开路径直接放行，不要求令牌")
    void publicPathShouldPass() {
        LxGatewayAuthFilter filter = filter(stubDecoder(), blacklist(Set.of()));

        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/bff/auth/login"));

        filter.filter(exchange, chain).block();

        assertThat(chainInvoked).isTrue();
    }

    @Test
    @DisplayName("受保护路径无令牌：401 + 统一 JSON 体")
    void missingTokenShouldBeRejected() {
        LxGatewayAuthFilter filter = filter(stubDecoder(), blacklist(Set.of()));
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/system/tenant/page"));

        filter.filter(exchange, chain).block();

        assertThat(chainInvoked).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getBodyAsString().block())
                .contains("\"code\":401")
                .contains("未认证");
    }

    @Test
    @DisplayName("非 Bearer 格式与空令牌：401")
    void malformedAuthorizationHeaderShouldBeRejected() {
        LxGatewayAuthFilter filter = filter(stubDecoder(), blacklist(Set.of()));

        MockServerWebExchange basic = MockServerWebExchange.from(MockServerHttpRequest.get("/system/user/page")
                .header(HttpHeaders.AUTHORIZATION, "Basic abc"));
        filter.filter(basic, chain).block();
        assertThat(basic.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        MockServerWebExchange empty = MockServerWebExchange.from(MockServerHttpRequest.get("/system/user/page")
                .header(HttpHeaders.AUTHORIZATION, "Bearer   "));
        filter.filter(empty, chain).block();
        assertThat(empty.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("验签失败：401 且不放行")
    void invalidTokenShouldBeRejected() {
        LxGatewayAuthFilter filter = filter(stubDecoder(), blacklist(Set.of()));
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/system/user/page")
                .header(HttpHeaders.AUTHORIZATION, "Bearer forged-token"));

        filter.filter(exchange, chain).block();

        assertThat(chainInvoked).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("凭证无效");
    }

    @Test
    @DisplayName("有效令牌且未拉黑：放行；重复请求命中缓存只解码一次")
    void validTokenShouldPassAndBeCached() {
        AtomicInteger decodeCount = new AtomicInteger();
        ReactiveJwtDecoder decoder = token -> {
            decodeCount.incrementAndGet();
            return "good-token".equals(token) ? Mono.just(jwt("jti-ok")) : Mono.error(new JwtException("bad"));
        };
        LxGatewayAuthFilter filter = filter(decoder, blacklist(Set.of()));

        for (int i = 0; i < 3; i++) {
            MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/system/user/page")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer good-token"));
            filter.filter(exchange, chain).block();
        }

        assertThat(chainInvoked).isTrue();
        assertThat(decodeCount).as("Caffeine 缓存生效后同令牌只应解码一次").hasValue(1);
    }

    @Test
    @DisplayName("黑名单令牌：即使验签通过也拒绝")
    void blacklistedTokenShouldBeRejected() {
        LxGatewayAuthFilter filter = filter(stubDecoder(), blacklist(Set.of("jti-blocked")));
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/system/user/page")
                .header(HttpHeaders.AUTHORIZATION, "Bearer blocked-token"));

        filter.filter(exchange, chain).block();

        assertThat(chainInvoked).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("凭证已失效");
    }

    @Test
    @DisplayName("/internal/** 一律 404：即使带了有效令牌也不转发（不暴露存在性）")
    void internalPathShouldBeHidden() {
        LxGatewayAuthFilter filter = filter(stubDecoder(), blacklist(Set.of()));
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/internal/system/user/auth")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer good-token"));

        filter.filter(exchange, chain).block();

        assertThat(chainInvoked).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("\"code\":1002");
    }

    private LxGatewayAuthFilter filter(ReactiveJwtDecoder decoder, LxTokenBlacklist blacklist) {
        Cache<String, Jwt> cache = Caffeine.newBuilder()
                .maximumSize(100)
                .expireAfterWrite(Duration.ofSeconds(60))
                .build();
        return new LxGatewayAuthFilter(PUBLIC_PATHS, decoder, blacklist, cache);
    }

    private static ReactiveJwtDecoder stubDecoder() {
        return token -> {
            if ("good-token".equals(token)) {
                return Mono.just(jwt("jti-ok"));
            }
            if ("blocked-token".equals(token)) {
                return Mono.just(jwt("jti-blocked"));
            }
            return Mono.error(new JwtException("bad token"));
        };
    }

    private static Jwt jwt(String jti) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("token-" + jti)
                .header("alg", "RS256")
                .claim("jti", jti)
                .subject("10001")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .build();
    }

    private static LxTokenBlacklist blacklist(Set<String> blocked) {
        return new LxTokenBlacklist() {
            @Override
            public Mono<Boolean> isBlacklisted(String jti) {
                return Mono.just(blocked.contains(jti));
            }

            @Override
            public Mono<Void> blacklist(String jti, Duration ttl) {
                return Mono.empty();
            }
        };
    }
}
