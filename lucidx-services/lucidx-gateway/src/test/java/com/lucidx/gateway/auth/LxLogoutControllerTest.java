package com.lucidx.gateway.auth;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import reactor.core.publisher.Mono;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 登出：把令牌 jti 写入黑名单，TTL 覆盖剩余有效期。
 */
@DisplayName("网关登出")
class LxLogoutControllerTest {

    private static LxTokenBlacklist recordInto(List<String> jtis, List<Duration> ttls) {
        return new LxTokenBlacklist() {
            @Override
            public Mono<Boolean> isBlacklisted(String jti) {
                return Mono.just(jtis.contains(jti));
            }

            @Override
            public Mono<Void> blacklist(String jti, Duration ttl) {
                jtis.add(jti);
                ttls.add(ttl);
                return Mono.empty();
            }
        };
    }

    @Test
    void decoderOutageDoesNotMasqueradeAsInvalidToken() {
        var store = recordInto(new ArrayList<>(), new ArrayList<>());
        var endpoint = new LxLogoutController(value -> Mono.error(new IllegalStateException("offline")), store);

        var result = endpoint.logout("Bearer valid").block();

        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result.getHeaders().getFirst("Retry-After")).isEqualTo("1");
    }

    @Test
    void redisWriteFailureIsRetryable() {
        var store = org.mockito.Mockito.mock(LxTokenBlacklist.class);
        org.mockito.Mockito.when(store.blacklist(org.mockito.Mockito.anyString(), org.mockito.Mockito.any()))
            .thenReturn(Mono.error(new IllegalStateException("redis")));
        var result = new LxLogoutController(t -> Mono.just(jwt()), store).logout("Bearer valid").block();
        assertThat(result.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(result.getHeaders().getFirst("Retry-After")).isEqualTo("1");
    }

    private static Jwt jwt() {
        Instant now = Instant.now();
        return Jwt.withTokenValue("any-token")
            .header("alg", "RS256")
            .claim("jti", "jti-1")
            .subject("10001")
            .issuedAt(now)
            .expiresAt(now.plusSeconds(3600))
            .build();
    }

    @Test
    @DisplayName("有效令牌：返回 200 并写入黑名单，TTL 接近剩余有效期")
    void logoutShouldBlacklistJti() {
        List<String> blacklisted = new ArrayList<>();
        List<Duration> ttls = new ArrayList<>();
        LxTokenBlacklist blacklist = recordInto(blacklisted, ttls);
        LxLogoutController controller = new LxLogoutController(token -> Mono.just(jwt()), blacklist);

        ResponseEntity<R<Void>> response = controller.logout("Bearer any-token").block();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().isSuccess()).isTrue();
        assertThat(blacklisted).containsExactly("jti-1");
        assertThat(ttls).hasSize(1);
        assertThat(ttls.get(0)).isBetween(Duration.ofMinutes(50), Duration.ofMinutes(61));
    }

    @Test
    @DisplayName("缺少 Authorization 头：401")
    void missingHeaderShouldBeRejected() {
        LxLogoutController controller = new LxLogoutController(token -> Mono.just(jwt()),
            recordInto(new ArrayList<>(), new ArrayList<>()));

        ResponseEntity<R<Void>> response = controller.logout(null).block();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().code()).isEqualTo(ErrorCode.UNAUTHORIZED.getCode());
    }

    @Test
    @DisplayName("无效令牌：401，不写黑名单")
    void invalidTokenShouldBeRejected() {
        List<String> blacklisted = new ArrayList<>();
        ReactiveJwtDecoder decoder = token -> Mono.error(new JwtException("bad"));
        LxLogoutController controller = new LxLogoutController(decoder, recordInto(blacklisted, new ArrayList<>()));

        ResponseEntity<R<Void>> response = controller.logout("Bearer broken").block();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(blacklisted).isEmpty();
    }
}
