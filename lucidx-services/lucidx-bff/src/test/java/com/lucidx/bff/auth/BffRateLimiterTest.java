package com.lucidx.bff.auth;

import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("BFF 登录限流")
class BffRateLimiterTest {

    @Test
    void shouldAllowWhenBelowThreshold() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(anyString())).thenReturn(Mono.just("0"));
        BffRateLimiter limiter = new BffRateLimiter(redis, new LxBffProperties());

        StepVerifier.create(limiter.check("127.0.0.1", "platform", "admin"))
                .assertNext(decision -> assertThat(decision.permitted()).isTrue())
                .verifyComplete();
    }

    @Test
    void shouldBlockAfterAccountThreshold() {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(anyString())).thenReturn(Mono.just("0")).thenReturn(Mono.just("5"));
        BffRateLimiter limiter = new BffRateLimiter(redis, new LxBffProperties());

        StepVerifier.create(limiter.check("127.0.0.1", "platform", "admin"))
                .assertNext(decision -> {
                    assertThat(decision.permitted()).isFalse();
                    assertThat(decision.retryAfterSeconds()).isPositive();
                })
                .verifyComplete();
    }
}
