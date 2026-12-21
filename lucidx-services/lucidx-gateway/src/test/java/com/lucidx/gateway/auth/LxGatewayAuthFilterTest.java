package com.lucidx.gateway.auth;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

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
            .claim("tenant_id", 33L)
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

    @Test
    void usesVerifiedJwtOnlyAndDoesNotRelabelApplicationFaults() {
        var auth = filter(stubDecoder(), blacklist(Set.of()));
        var resolver = new com.lucidx.common.gateway.ratelimit.LxTenantKeyResolver(
            new com.lucidx.common.gateway.property.LxGatewayProperties());
        for (String forged : List.of("1", "999", "untrusted")) {
            var exchange = authenticatedExchange(forged);
            auth.filter(exchange, ex -> {
                assertThat(resolver.resolve(ex).block()).isEqualTo("tenant:33:user:10001");
                return Mono.empty();
            }).block();
            assertThat(exchange.getResponse().getStatusCode()).isNull();
        }
        var exchange = authenticatedExchange("1");
        reactor.test.StepVerifier.create(auth.filter(exchange, ex -> Mono.error(new IllegalArgumentException("business"))))
            .expectErrorMessage("business").verify();
    }

    @Test
    void unavailableDecoderFailsClosedWithoutLeakingDetails() {
        var unavailable = filter(raw -> Mono.error(new IllegalStateException("upstream")), blacklist(Set.of()));
        var exchange = authenticatedExchange("99");

        unavailable.filter(exchange, chain).block();

        assertThat(chainInvoked).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(exchange.getResponse().getHeaders().getFirst("Retry-After")).isEqualTo("1");
        assertThat(exchange.getResponse().getBodyAsString().block()).doesNotContain("upstream");
    }

    @Test
    void redisFailureIsUnavailableNotInvalidTokenAndNeverFallsThrough() {
        var store = org.mockito.Mockito.mock(LxTokenBlacklist.class);
        org.mockito.Mockito.when(store.isBlacklisted("jti-ok")).thenReturn(Mono.error(new IllegalStateException("down")));
        var exchange = authenticatedExchange("1");
        filter(stubDecoder(), store).filter(exchange, chain).block();
        assertThat(chainInvoked).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(exchange.getResponse().getHeaders().getFirst("Retry-After")).isEqualTo("1");
        assertThat(exchange.getResponse().getBodyAsString().block()).contains("1005").doesNotContain("down");
    }

    @Test
    void missingTenantMissingJtiOrExpiredCachedIdentityIsRejected() {
        for (String missing : List.of("tenant_id", "jti", "exp", "sub", "expired")) {
            Instant now = Instant.now();
            var token = Jwt.withTokenValue("redacted").header("alg", "RS256")
                .subject("42").claim("tenant_id", "11").claim("jti", "123")
                .issuedAt(now.minusSeconds(240)).expiresAt(now.plusSeconds(missing.equals("expired") ? -1 : 100))
                .claims(values -> values.remove(missing)).build();
            var exchange = authenticatedExchange("24");
            filter(raw -> Mono.just(token), blacklist(Set.of())).filter(exchange, chain).block();
            assertThat(chainInvoked).isFalse();
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
    }

    private MockServerWebExchange authenticatedExchange(String forged) {
        return MockServerWebExchange.from(MockServerHttpRequest.get("/system/user/page")
            .header("X-Tenant-ID", forged).header(HttpHeaders.AUTHORIZATION, "Bearer good-token"));
    }

    private LxGatewayAuthFilter filter(ReactiveJwtDecoder decoder, LxTokenBlacklist blacklist) {
        Cache<String, Jwt> cache = Caffeine.newBuilder()
            .maximumSize(100)
            .expireAfterWrite(Duration.ofSeconds(60))
            .build();
        return new LxGatewayAuthFilter(PUBLIC_PATHS, decoder, blacklist, cache);
    }
}
