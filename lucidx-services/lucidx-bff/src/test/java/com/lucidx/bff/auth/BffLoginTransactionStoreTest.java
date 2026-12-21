package com.lucidx.bff.auth;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("BFF 登录事务存储")
class BffLoginTransactionStoreTest {

	private ReactiveStringRedisTemplate redis;
	private ReactiveValueOperations<String, String> valueOps;
	private BffLoginTransactionStore store;
	private JsonMapper objectMapper;

	private static void assertStorageUnavailable(Mono<?> mono) {
		StepVerifier.create(mono)
			.expectErrorSatisfies(error -> {
				assertThat(error).isInstanceOf(BffException.class);
				assertThat(((BffException) error).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
				assertThat(((BffException) error).getCode()).isEqualTo(1005);
				assertThat(((BffException) error).getMessage()).isEqualTo("登录事务存储暂不可用，请稍后重试");
			})
			.verify();
	}

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		this.redis = mock(ReactiveStringRedisTemplate.class);
		this.valueOps = mock(ReactiveValueOperations.class);
		when(this.redis.opsForValue()).thenReturn(this.valueOps);
		this.objectMapper = JsonMapper.builder().build();
		this.store = new BffLoginTransactionStore(this.redis, this.objectMapper);
	}

	@Test
	@DisplayName("OIDC 事务保存 5 分钟，键绑定浏览器令牌，内容可还原")
	void saveOidcShouldPersistWithBrowserBoundKeyAndTtl() {
		when(this.valueOps.set(anyString(), anyString(), any(Duration.class)))
			.thenReturn(Mono.just(true));
		BffLoginTransactionStore.OidcTransaction tx = new BffLoginTransactionStore.OidcTransaction("acme",
				"state-1", "nonce-1", "verifier-1");

		StepVerifier.create(this.store.saveOidc("browser-token-1", tx)).verifyComplete();

		ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
		ArgumentCaptor<Duration> ttlCaptor = ArgumentCaptor.forClass(Duration.class);
		verify(this.valueOps).set(eq("lucidx:bff:login:v2:oidc:" + BffTokens.sha256("browser-token-1")),
			jsonCaptor.capture(), ttlCaptor.capture());
		assertThat(ttlCaptor.getValue()).isEqualTo(Duration.ofMinutes(5));
		assertThat(jsonCaptor.getValue()).contains("state-1").contains("nonce-1").contains("verifier-1");
	}

	@Test
	@DisplayName("OIDC 事务保存失败：映射为 503 存储不可用")
	void saveOidcFailureShouldMapToServiceUnavailable() {
		when(this.valueOps.set(anyString(), anyString(), any(Duration.class)))
			.thenReturn(Mono.error(new IllegalStateException("this.redis down")));

		assertStorageUnavailable(this.store.saveOidc("browser-token-1",
			new BffLoginTransactionStore.OidcTransaction("acme", "s", "n", "v")));
	}

	@Test
	@DisplayName("OIDC 事务消费为 getAndDelete 一次性读取并反序列化")
	void consumeOidcShouldGetAndDeleteAndDeserialize() throws Exception {
		String json = this.objectMapper.writeValueAsString(
			new BffLoginTransactionStore.OidcTransaction("acme", "state-1", "nonce-1", "verifier-1"));
		when(this.valueOps.getAndDelete("lucidx:bff:login:v2:oidc:" + BffTokens.sha256("browser-token-1")))
			.thenReturn(Mono.just(json));

		StepVerifier.create(this.store.consumeOidc("browser-token-1"))
			.assertNext(tx -> {
				assertThat(tx.tenantCode()).isEqualTo("acme");
				assertThat(tx.state()).isEqualTo("state-1");
				assertThat(tx.nonce()).isEqualTo("nonce-1");
				assertThat(tx.verifier()).isEqualTo("verifier-1");
			})
			.verifyComplete();
	}

	@Test
	@DisplayName("OIDC 事务不存在返回空；损坏数据或存储异常映射为 503")
	void consumeOidcShouldHandleMissingCorruptAndFailedStorage() {
		when(this.valueOps.getAndDelete("lucidx:bff:login:v2:oidc:" + BffTokens.sha256("missing")))
			.thenReturn(Mono.empty());
		StepVerifier.create(this.store.consumeOidc("missing")).verifyComplete();

		when(this.valueOps.getAndDelete("lucidx:bff:login:v2:oidc:" + BffTokens.sha256("corrupt")))
			.thenReturn(Mono.just("{not-json"));
		assertStorageUnavailable(this.store.consumeOidc("corrupt"));

		when(this.valueOps.getAndDelete("lucidx:bff:login:v2:oidc:" + BffTokens.sha256("down")))
			.thenReturn(Mono.error(new IllegalStateException("this.redis down")));
		assertStorageUnavailable(this.store.consumeOidc("down"));
	}

	@Test
	@DisplayName("密码登录事务保存 2 分钟并可读取；空白 state 不访问存储")
	void passwordTransactionShouldSaveLoadAndIgnoreBlankState() {
		when(this.valueOps.set(anyString(), anyString(), any(Duration.class)))
			.thenReturn(Mono.just(true));

		StepVerifier.create(this.store.save("state-1", "verifier-1", "nonce-1", "acme", "alice")).verifyComplete();
		ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
		ArgumentCaptor<Duration> ttlCaptor = ArgumentCaptor.forClass(Duration.class);
		verify(this.valueOps).set(eq("lucidx:bff:login:v2:form:" + BffTokens.sha256("state-1")),
			jsonCaptor.capture(), ttlCaptor.capture());
		assertThat(ttlCaptor.getValue()).isEqualTo(Duration.ofMinutes(2));

		when(this.valueOps.get("lucidx:bff:login:v2:form:" + BffTokens.sha256("state-1")))
			.thenReturn(Mono.just(jsonCaptor.getValue()));
		StepVerifier.create(this.store.load("state-1"))
			.assertNext(tx -> {
				assertThat(tx.username()).isEqualTo("alice");
				assertThat(tx.tenantCode()).isEqualTo("acme");
				assertThat(tx.verifier()).isEqualTo("verifier-1");
				assertThat(tx.nonce()).isEqualTo("nonce-1");
			})
			.verifyComplete();

		StepVerifier.create(this.store.load(" ")).verifyComplete();
		StepVerifier.create(this.store.delete(null)).verifyComplete();
		verify(this.redis, never()).delete(anyString());
	}

	@Test
	void saveWhenRedisDoesNotAcknowledgeFailsClosed() {
		when(this.valueOps.set(anyString(), anyString(), any(Duration.class)))
			.thenReturn(Mono.just(false)).thenReturn(Mono.empty());
		assertStorageUnavailable(this.store.save("state", "v", "n", "acme", "user"));
		assertStorageUnavailable(this.store.saveOidc("browser",
			new BffLoginTransactionStore.OidcTransaction("acme", "s", "n", "v")));
	}

	@Test
	void transactionDiagnosticsOmitVerifierNonceAndState() {
		BffLoginTransactionStore.Transaction tx = new BffLoginTransactionStore.Transaction("hidden",
				"hidden", "acme", "user");
		BffLoginTransactionStore.OidcTransaction oidc = new BffLoginTransactionStore.OidcTransaction("acme",
				"hidden", "hidden", "hidden");

		assertThat(tx.toString()).doesNotContain("hidden");
		assertThat(oidc.toString()).doesNotContain("hidden");
	}

	@Test
	@DisplayName("密码登录事务存储异常统一映射为 503 存储不可用")
	void passwordTransactionStorageFailureShouldBeMapped() {
		when(this.valueOps.set(anyString(), anyString(), any(Duration.class)))
			.thenReturn(Mono.error(new IllegalStateException("this.redis down")));
		assertStorageUnavailable(this.store.save("state-1", "v", "n", "acme", "alice"));

		when(this.valueOps.get("lucidx:bff:login:v2:form:" + BffTokens.sha256("corrupt")))
			.thenReturn(Mono.just("{bad"));
		assertStorageUnavailable(this.store.load("corrupt"));
	}

	@Test
	@DisplayName("删除事务调用 Redis 删除并完成")
	void deleteShouldRemoveKey() {
		when(this.redis.delete("lucidx:bff:login:v2:form:" + BffTokens.sha256("state-1")))
			.thenReturn(Mono.just(1L));

		StepVerifier.create(this.store.delete("state-1")).verifyComplete();
		verify(this.redis).delete("lucidx:bff:login:v2:form:" + BffTokens.sha256("state-1"));
	}
}
