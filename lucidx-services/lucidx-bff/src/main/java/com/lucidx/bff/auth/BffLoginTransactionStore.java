package com.lucidx.bff.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.Duration;

@Service
public class BffLoginTransactionStore {

    private static final String PREFIX = "lucidx:bff:login:";
    private final ReactiveStringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public BffLoginTransactionStore(ReactiveStringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public Mono<Void> save(String state, String verifier, String nonce, String tenantCode, String username) {
        Transaction transaction = new Transaction(verifier, nonce, tenantCode, username);
        return Mono.fromCallable(() -> objectMapper.writeValueAsString(transaction))
            .flatMap(json -> redis.opsForValue().set(PREFIX + state, json, Duration.ofMinutes(2)).then())
            .onErrorMap(error -> new BffException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                1005, "登录事务存储暂不可用，请稍后重试"));
    }

    public Mono<Transaction> load(String state) {
        if (state == null || state.isBlank()) return Mono.empty();
        return redis.opsForValue().get(PREFIX + state)
            .flatMap(json -> Mono.fromCallable(() -> objectMapper.readValue(json, Transaction.class)))
            .onErrorMap(error -> new BffException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                1005, "登录事务存储暂不可用，请稍后重试"));
    }

    public Mono<Void> delete(String state) {
        if (state == null || state.isBlank()) return Mono.empty();
        return redis.delete(PREFIX + state).then();
    }

    public Mono<Void> saveOidc(String browserToken, OidcTransaction tx) {
        return Mono.fromCallable(() -> objectMapper.writeValueAsString(tx))
            .flatMap(json -> redis.opsForValue().set(PREFIX + "oidc:" + browserToken, json, Duration.ofMinutes(5))).then()
            .onErrorMap(error -> new BffException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                1005, "登录事务存储暂不可用，请稍后重试"));
    }

    public Mono<OidcTransaction> consumeOidc(String browserToken) {
        return redis.opsForValue().getAndDelete(PREFIX + "oidc:" + browserToken)
            .flatMap(json -> Mono.fromCallable(() -> objectMapper.readValue(json, OidcTransaction.class)))
            .onErrorMap(error -> new BffException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                1005, "登录事务存储暂不可用，请稍后重试"));
    }

    public record OidcTransaction(String tenantCode, String state, String nonce, String verifier) {
    }

    public record Transaction(String verifier, String nonce, String tenantCode, String username) {
    }
}
