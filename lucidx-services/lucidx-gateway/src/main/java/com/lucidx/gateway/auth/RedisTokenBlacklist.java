package com.lucidx.gateway.auth;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Redis 实现的黑名单。
 */
public class RedisTokenBlacklist implements LxTokenBlacklist {

    private final ReactiveStringRedisTemplate redis;
    private final String keyPrefix;

    public RedisTokenBlacklist(ReactiveStringRedisTemplate redis, String keyPrefix) {
        this.redis = redis;
        this.keyPrefix = keyPrefix;
    }

    @Override
    public Mono<Boolean> isBlacklisted(String jti) {
        if (jti == null || jti.isBlank()) {
            return Mono.just(false);
        }
        return redis.hasKey(keyPrefix + jti)
            .switchIfEmpty(Mono.error(new IllegalStateException("黑名单查询无结果")));
    }

    @Override
    public Mono<Void> blacklist(String jti, Duration ttl) {
        if (jti == null || jti.isBlank()) {
            return Mono.empty();
        }
        Duration effective = ttl == null || ttl.isNegative() || ttl.isZero() ? Duration.ofSeconds(1) : ttl;
        return redis.opsForValue().set(keyPrefix + jti, "1", effective)
            .filter(Boolean.TRUE::equals)
            .switchIfEmpty(Mono.error(new IllegalStateException("黑名单写入未确认"))).then();
    }
}
