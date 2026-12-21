package com.lucidx.bff.auth;

import java.time.Duration;

import org.jspecify.annotations.Nullable;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class BffLoginTransactionStore {

	private static final String FORM_PREFIX = "lucidx:bff:login:v2:form:";

	private static final String OIDC = "lucidx:bff:login:v2:oidc:";

	private final ReactiveStringRedisTemplate redis;

	private final ObjectMapper objectMapper;

	public BffLoginTransactionStore(ReactiveStringRedisTemplate redis, ObjectMapper objectMapper) {
		this.redis = redis;
		this.objectMapper = objectMapper;
	}

	public Mono<Void> save(String state, String verifier, String nonce, String tenantCode,
			String username) {
		Transaction transaction = new Transaction(verifier, nonce, tenantCode, username);
		return write(FORM_PREFIX + BffTokens.sha256(state), transaction, Duration.ofMinutes(2));
	}

	public Mono<Transaction> load(@Nullable String state) {
		if (state == null || state.isBlank()) {
			return Mono.empty();
		}
		return this.redis.opsForValue().get(FORM_PREFIX + BffTokens.sha256(state))
			.map(json -> this.objectMapper.readValue(json, Transaction.class))
			.onErrorMap(this::unavailable);
	}

	public Mono<Void> delete(@Nullable String state) {
		if (state == null || state.isBlank()) {
			return Mono.empty();
		}
		return this.redis.delete(FORM_PREFIX + BffTokens.sha256(state))
			.onErrorMap(this::unavailable)
			.then();
	}

	public Mono<Void> saveOidc(String browserToken, OidcTransaction transaction) {
		return write(OIDC + BffTokens.sha256(browserToken), transaction, Duration.ofMinutes(5));
	}

	public Mono<OidcTransaction> consumeOidc(String browserToken) {
		return this.redis.opsForValue().getAndDelete(OIDC + BffTokens.sha256(browserToken))
			.map(json -> this.objectMapper.readValue(json, OidcTransaction.class))
			.onErrorMap(this::unavailable);
	}

	private Mono<Void> write(String key, Object transaction, Duration ttl) {
		return Mono.fromCallable(() -> this.objectMapper.writeValueAsString(transaction))
			.flatMap(json -> this.redis.opsForValue().set(key, json, ttl))
			.filter(Boolean.TRUE::equals)
			.switchIfEmpty(Mono.error(() -> new IllegalStateException("Redis 未确认事务写入")))
			.onErrorMap(this::unavailable)
			.then();
	}

	private BffException unavailable(Throwable cause) {
		return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005,
			"登录事务存储暂不可用，请稍后重试", cause);
	}

	public record OidcTransaction(String tenantCode, String state, String nonce, String verifier) {

		@Override
		public String toString() {
			return "OidcTransaction[redacted]";
		}
	}

	public record Transaction(String verifier, String nonce, String tenantCode, String username) {

		@Override
		public String toString() {
			return "Transaction[redacted]";
		}
	}
}
