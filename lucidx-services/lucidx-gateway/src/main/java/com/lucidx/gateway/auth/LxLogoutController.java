package com.lucidx.gateway.auth;
import java.time.Duration;
import java.time.Instant;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;

/**
 * 登出：把当前令牌的 jti 加入黑名单（TTL 取剩余有效期）。
 *
 * <p>为什么登出放网关而不是 auth：网关是唯一入口且已持有验签能力；
 * auth 的会话存储只看授权记录，不需要为「撤销一个 access_token」再暴露内部接口。</p>
 */
@RestController
public class LxLogoutController {

    private final ReactiveJwtDecoder jwtDecoder;
    private final LxTokenBlacklist blacklist;

    public LxLogoutController(ReactiveJwtDecoder jwtDecoder, LxTokenBlacklist blacklist) {
        this.jwtDecoder = jwtDecoder;
        this.blacklist = blacklist;
    }

    private static Duration ttlOf(Jwt jwt) {
        Instant expiresAt = jwt.getExpiresAt();
        Duration remaining = Duration.between(Instant.now(), expiresAt);
        return remaining.isNegative() || remaining.isZero() ? Duration.ofSeconds(1) : remaining;
    }

    @PostMapping("/api/auth/logout")
    public Mono<ResponseEntity<R<Void>>> logout(
        @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return Mono.just(ResponseEntity.status(401)
                .body(R.<Void>fail(ErrorCode.UNAUTHORIZED, "未认证或凭证已失效")));
        }
        String token = authorization.substring("Bearer ".length()).trim();
        var invalid = ResponseEntity.status(401)
            .body(R.<Void>fail(ErrorCode.UNAUTHORIZED, "凭证无效或已过期"));
        var unavailable = ResponseEntity.status(503)
            .header(HttpHeaders.RETRY_AFTER, "1")
            .body(R.<Void>fail(ErrorCode.REMOTE_CALL_FAILED, "撤销服务暂不可用"));

        return Mono.defer(() -> jwtDecoder.decode(token))
            .filter(jwt -> jwt.getId() != null && !jwt.getId().isBlank()
                && jwt.getExpiresAt() != null && jwt.getExpiresAt().isAfter(Instant.now()))
            .flatMap(jwt -> Mono.defer(() -> blacklist.blacklist(jwt.getId(), ttlOf(jwt)))
                .timeout(Duration.ofSeconds(2))
                .thenReturn(ResponseEntity.ok(R.<Void>ok()))
                .onErrorReturn(unavailable))
            .defaultIfEmpty(invalid)
            .onErrorReturn(JwtException.class, invalid)
            .onErrorReturn(unavailable);
    }
}
