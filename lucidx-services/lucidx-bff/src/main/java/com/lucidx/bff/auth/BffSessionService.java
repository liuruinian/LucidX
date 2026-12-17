package com.lucidx.bff.auth;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.bff.config.LxBffProperties;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class BffSessionService {

    private static final String KEY_PREFIX = "lucidx:bff:session:";
    private static final String ALIAS_PREFIX = "lucidx:bff:session-alias:";
    private static final String LOCK_PREFIX = "lucidx:bff:lock:";
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final ReactiveStringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final LxBffProperties properties;

    public BffSessionService(ReactiveStringRedisTemplate redis, ObjectMapper objectMapper, LxBffProperties properties) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public Mono<BffSession> load(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return Mono.empty();
        return redis.opsForValue().get(KEY_PREFIX + sessionId)
                .switchIfEmpty(redis.opsForValue().get(ALIAS_PREFIX + sessionId)
                        .flatMap(newId -> redis.opsForValue().get(KEY_PREFIX + newId)))
                .flatMap(json -> Mono.fromCallable(() -> objectMapper.readValue(json, BffSession.class)))
                .onErrorMap(error -> storageError(error));
    }

    public Mono<BffSession> touch(String sessionId) {
        Instant now = Instant.now();
        return load(sessionId)
                .flatMap(session -> {
                    if (session.expired(now, properties.getIdleTimeout())) {
                        return delete(sessionId).thenReturn(session);
                    }
                    session.setLastSeenAt(now);
                    return save(session).thenReturn(session);
                });
    }

    public Mono<Boolean> exists(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return Mono.just(false);
        return redis.hasKey(KEY_PREFIX + sessionId).onErrorMap(error -> storageError(error));
    }

    public Mono<Void> save(BffSession session) {
        Instant now = Instant.now();
        long ttlSeconds = session.expiresIn(now, properties.getIdleTimeout());
        if (ttlSeconds <= 0) {
            return delete(session.getSessionId());
        }
        try {
            String json = objectMapper.writeValueAsString(session);
            return redis.opsForValue().set(KEY_PREFIX + session.getSessionId(), json,
                            Duration.ofSeconds(Math.max(1, ttlSeconds)))
                    .onErrorMap(error -> storageError(error))
                    .then();
        } catch (JsonProcessingException error) {
            return Mono.error(storageError(error));
        }
    }

    public Mono<Void> saveAlias(String oldSessionId, String newSessionId) {
        return redis.opsForValue().set(ALIAS_PREFIX + oldSessionId, newSessionId, Duration.ofSeconds(30))
                .onErrorMap(error -> storageError(error))
                .then();
    }

    public Mono<Void> delete(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return Mono.empty();
        return redis.delete(KEY_PREFIX + sessionId)
                .onErrorMap(error -> storageError(error))
                .then();
    }

    public Mono<Boolean> tryLock(String sessionId, String lockToken) {
        return redis.opsForValue().setIfAbsent(LOCK_PREFIX + sessionId, lockToken, Duration.ofSeconds(10))
                .onErrorMap(error -> storageError(error));
    }

    public Mono<Boolean> unlock(String sessionId, String lockToken) {
        return redis.execute(UNLOCK_SCRIPT, List.of(LOCK_PREFIX + sessionId), lockToken)
                .next()
                .map(result -> result != null && result == 1L)
                .onErrorMap(error -> storageError(error));
    }

    private BffException storageError(Throwable error) {
        if (error instanceof BffException bffException) return bffException;
        return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005, "会话存储暂不可用，请稍后重试");
    }
}
