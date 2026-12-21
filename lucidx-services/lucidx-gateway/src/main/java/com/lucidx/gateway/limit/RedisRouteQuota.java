package com.lucidx.gateway.limit;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * 以 Redis 时钟补充令牌。单 key 原子脚本适用于 Cluster，未收到确定的结果时由过滤器返回 503。
 */
@Component
final class RedisRouteQuota implements RouteQuota {
    private static final RedisScript<Long> TAKE = RedisScript.of("""
        local clock = redis.call('TIME')
        local now = tonumber(clock[1]) * 1000 + math.floor(tonumber(clock[2]) / 1000)
        local rate, burst = tonumber(ARGV[1]), tonumber(ARGV[2])
        local previous = redis.call('HMGET', KEYS[1], 'tokens', 'time')
        local elapsed = math.max(0, now - (tonumber(previous[2]) or now))
        local tokens = math.min(burst, (tonumber(previous[1]) or burst) + rate * elapsed / 1000)
        local allowed = 0
        if tokens >= 1 then
            tokens = tokens - 1
            allowed = 1
        end
        redis.call('HSET', KEYS[1], 'tokens', tokens, 'time', now)
        redis.call('PEXPIRE', KEYS[1], math.max(1000, math.ceil(2000 * burst / rate)))
        return allowed
        """, Long.class);

    private final ReactiveStringRedisTemplate redis;

    RedisRouteQuota(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    static String key(String route, String identity) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest((route + "\0" + identity)
                .getBytes(StandardCharsets.UTF_8));
            return "lucidx:gateway:rate:{" + HexFormat.of().formatHex(digest) + "}";
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Override
    public Mono<Boolean> acquire(String route, String identity, int rate, int burst) {
        return redis.execute(TAKE, List.of(key(route, identity)), List.of(String.valueOf(rate), String.valueOf(burst)))
            .single().map(value -> value == 1L);
    }
}
