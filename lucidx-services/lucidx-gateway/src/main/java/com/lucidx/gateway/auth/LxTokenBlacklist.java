package com.lucidx.gateway.auth;

import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * 令牌黑名单（按 jti）。
 *
 * <p>JWT 无状态、签发后无法收回，只能靠黑名单：登出/踢下线时把 jti 写入 Redis，
 * TTL 取令牌剩余有效期，过期自动清理。</p>
 */
public interface LxTokenBlacklist {

    Mono<Boolean> isBlacklisted(String jti);

    Mono<Void> blacklist(String jti, Duration ttl);
}
