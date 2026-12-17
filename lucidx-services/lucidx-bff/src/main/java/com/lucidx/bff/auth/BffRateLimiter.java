package com.lucidx.bff.auth;

import com.lucidx.bff.config.LxBffProperties;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;

@Service
public class BffRateLimiter {

    private final ReactiveStringRedisTemplate redis;
    private final LxBffProperties properties;

    public BffRateLimiter(ReactiveStringRedisTemplate redis, LxBffProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public Mono<Decision> check(String ip, String tenantCode, String username) {
        Instant now = Instant.now();
        var rate = properties.getRateLimit();
        String ipKey = key("ip", ip, rate.getIpWindow(), now);
        String accountKey = key("account", tenantCode + "\0" + username, rate.getAccountWindow(), now);
        return Mono.zip(count(ipKey), count(accountKey))
                .map(tuple -> {
                    long ipRetry = retryAfter(rate.getIpWindow(), now);
                    long accountRetry = retryAfter(rate.getAccountWindow(), now);
                    if (tuple.getT1() >= rate.getIpMaxAttempts()) {
                        return Decision.blocked(ipRetry);
                    }
                    if (tuple.getT2() >= rate.getAccountMaxAttempts()) {
                        return Decision.blocked(accountRetry);
                    }
                    return Decision.allowed();
                });
    }

    public Mono<Decision> recordFailure(String ip, String tenantCode, String username) {
        Instant now = Instant.now();
        var rate = properties.getRateLimit();
        String ipKey = key("ip", ip, rate.getIpWindow(), now);
        String accountKey = key("account", tenantCode + "\0" + username, rate.getAccountWindow(), now);
        return Mono.zip(increment(ipKey, rate.getIpWindow()), increment(accountKey, rate.getAccountWindow()))
                .map(tuple -> {
                    if (tuple.getT1() >= rate.getIpMaxAttempts()) {
                        return Decision.blocked(retryAfter(rate.getIpWindow(), now));
                    }
                    if (tuple.getT2() >= rate.getAccountMaxAttempts()) {
                        return Decision.blocked(retryAfter(rate.getAccountWindow(), now));
                    }
                    return Decision.allowed();
                });
    }

    public Mono<Boolean> resetAccount(String tenantCode, String username) {
        String key = key("account", tenantCode + "\0" + username,
                properties.getRateLimit().getAccountWindow(), Instant.now());
        return redis.delete(key).map(count -> count > 0);
    }

    private Mono<Long> count(String key) {
        return redis.opsForValue().get(key)
                .defaultIfEmpty("0")
                .map(Long::valueOf)
                .onErrorMap(error -> new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005,
                        "限流服务暂不可用，请稍后重试"));
    }

    private Mono<Long> increment(String key, Duration window) {
        return redis.opsForValue().increment(key)
                .flatMap(value -> {
                    if (value != null && value == 1L) {
                        return redis.expire(key, window).thenReturn(value);
                    }
                    return Mono.just(value == null ? 0L : value);
                })
                .onErrorMap(error -> new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005,
                        "限流服务暂不可用，请稍后重试"));
    }

    private static String key(String dimension, String identity, Duration window, Instant now) {
        long windowSeconds = Math.max(1, window.toSeconds());
        long bucket = now.getEpochSecond() / windowSeconds;
        return "lucidx:bff:ratelimit:" + dimension + ":" + BffTokens.sha256(identity) + ":" + bucket;
    }

    private static long retryAfter(Duration window, Instant now) {
        long windowSeconds = Math.max(1, window.toSeconds());
        return windowSeconds - (now.getEpochSecond() % windowSeconds);
    }

    public record Decision(boolean permitted, long retryAfterSeconds) {
        public static Decision allowed() {
            return new Decision(true, 0);
        }

        public static Decision blocked(long retryAfterSeconds) {
            return new Decision(false, retryAfterSeconds);
        }
    }
}
