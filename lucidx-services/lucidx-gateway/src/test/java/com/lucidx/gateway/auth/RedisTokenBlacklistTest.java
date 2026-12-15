package com.lucidx.gateway.auth;

import com.lucidx.test.support.container.LxRedisContainer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 黑名单的真实 Redis 行为：写入即生效、按剩余有效期过期。
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Redis 令牌黑名单")
class RedisTokenBlacklistTest {

    private static LettuceConnectionFactory connectionFactory;
    private static ReactiveStringRedisTemplate redis;
    private static RedisTokenBlacklist blacklist;

    @BeforeAll
    static void startRedis() {
        LxRedisContainer.get();
        connectionFactory = new LettuceConnectionFactory(LxRedisContainer.host(), LxRedisContainer.port());
        connectionFactory.afterPropertiesSet();
        redis = new ReactiveStringRedisTemplate(connectionFactory);
        blacklist = new RedisTokenBlacklist(redis, "lucidx:test:blacklist:");
    }

    @AfterAll
    static void stopRedis() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @Test
    @DisplayName("拉黑后立即命中；TTL 按给定剩余有效期设置；空 jti 视为未拉黑")
    void shouldBlacklistWithTtl() {
        String jti = "jti-" + System.nanoTime();
        assertThat(blacklist.isBlacklisted(jti).block()).isFalse();

        blacklist.blacklist(jti, Duration.ofMinutes(5)).block();

        assertThat(blacklist.isBlacklisted(jti).block()).isTrue();
        Duration ttl = redis.getExpire("lucidx:test:blacklist:" + jti).block();
        assertThat(ttl).isNotNull();
        assertThat(ttl.getSeconds()).isBetween(1L, 300L);
        assertThat(blacklist.isBlacklisted(null).block()).isFalse();
        assertThat(blacklist.isBlacklisted(" ").block()).isFalse();
    }
}
