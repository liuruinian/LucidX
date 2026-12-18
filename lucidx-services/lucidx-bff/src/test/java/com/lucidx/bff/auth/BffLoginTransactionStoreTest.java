package com.lucidx.bff.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpStatus;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("BFF 登录事务存储")
class BffLoginTransactionStoreTest {

    private ReactiveStringRedisTemplate redis;
    private ReactiveValueOperations<String, String> valueOps;
    private BffLoginTransactionStore store;
    private ObjectMapper objectMapper;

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
        redis = mock(ReactiveStringRedisTemplate.class);
        valueOps = mock(ReactiveValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        objectMapper = new ObjectMapper();
        store = new BffLoginTransactionStore(redis, objectMapper);
    }

    @Test
    @DisplayName("OIDC 事务保存 5 分钟，键绑定浏览器令牌，内容可还原")
    void saveOidcShouldPersistWithBrowserBoundKeyAndTtl() {
        when(valueOps.set(anyString(), anyString(), any(Duration.class))).thenReturn(Mono.just(true));
        var tx = new BffLoginTransactionStore.OidcTransaction("acme", "state-1", "nonce-1", "verifier-1");

        StepVerifier.create(store.saveOidc("browser-token-1", tx)).verifyComplete();

        var jsonCaptor = ArgumentCaptor.forClass(String.class);
        var ttlCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(valueOps).set(eq("lucidx:bff:login:oidc:browser-token-1"), jsonCaptor.capture(), ttlCaptor.capture());
        assertThat(ttlCaptor.getValue()).isEqualTo(Duration.ofMinutes(5));
        assertThat(jsonCaptor.getValue()).contains("state-1").contains("nonce-1").contains("verifier-1");
    }

    @Test
    @DisplayName("OIDC 事务保存失败：映射为 503 存储不可用")
    void saveOidcFailureShouldMapToServiceUnavailable() {
        when(valueOps.set(anyString(), anyString(), any(Duration.class)))
            .thenReturn(Mono.error(new IllegalStateException("redis down")));

        assertStorageUnavailable(store.saveOidc("browser-token-1",
            new BffLoginTransactionStore.OidcTransaction("acme", "s", "n", "v")));
    }

    @Test
    @DisplayName("OIDC 事务消费为 getAndDelete 一次性读取并反序列化")
    void consumeOidcShouldGetAndDeleteAndDeserialize() throws Exception {
        String json = objectMapper.writeValueAsString(
            new BffLoginTransactionStore.OidcTransaction("acme", "state-1", "nonce-1", "verifier-1"));
        when(valueOps.getAndDelete("lucidx:bff:login:oidc:browser-token-1")).thenReturn(Mono.just(json));

        StepVerifier.create(store.consumeOidc("browser-token-1"))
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
        when(valueOps.getAndDelete("lucidx:bff:login:oidc:missing")).thenReturn(Mono.empty());
        StepVerifier.create(store.consumeOidc("missing")).verifyComplete();

        when(valueOps.getAndDelete("lucidx:bff:login:oidc:corrupt")).thenReturn(Mono.just("{not-json"));
        assertStorageUnavailable(store.consumeOidc("corrupt"));

        when(valueOps.getAndDelete("lucidx:bff:login:oidc:down"))
            .thenReturn(Mono.error(new IllegalStateException("redis down")));
        assertStorageUnavailable(store.consumeOidc("down"));
    }

    @Test
    @DisplayName("密码登录事务保存 2 分钟并可读取；空白 state 不访问存储")
    void passwordTransactionShouldSaveLoadAndIgnoreBlankState() {
        when(valueOps.set(anyString(), anyString(), any(Duration.class))).thenReturn(Mono.just(true));

        StepVerifier.create(store.save("state-1", "verifier-1", "nonce-1", "acme", "alice")).verifyComplete();
        var jsonCaptor = ArgumentCaptor.forClass(String.class);
        var ttlCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(valueOps).set(eq("lucidx:bff:login:state-1"), jsonCaptor.capture(), ttlCaptor.capture());
        assertThat(ttlCaptor.getValue()).isEqualTo(Duration.ofMinutes(2));

        when(valueOps.get("lucidx:bff:login:state-1")).thenReturn(Mono.just(jsonCaptor.getValue()));
        StepVerifier.create(store.load("state-1"))
            .assertNext(tx -> {
                assertThat(tx.username()).isEqualTo("alice");
                assertThat(tx.tenantCode()).isEqualTo("acme");
                assertThat(tx.verifier()).isEqualTo("verifier-1");
                assertThat(tx.nonce()).isEqualTo("nonce-1");
            })
            .verifyComplete();

        StepVerifier.create(store.load(" ")).verifyComplete();
        StepVerifier.create(store.delete(null)).verifyComplete();
        verify(redis, never()).delete(anyString());
    }

    @Test
    @DisplayName("密码登录事务存储异常统一映射为 503 存储不可用")
    void passwordTransactionStorageFailureShouldBeMapped() {
        when(valueOps.set(anyString(), anyString(), any(Duration.class)))
            .thenReturn(Mono.error(new IllegalStateException("redis down")));
        assertStorageUnavailable(store.save("state-1", "v", "n", "acme", "alice"));

        when(valueOps.get("lucidx:bff:login:corrupt")).thenReturn(Mono.just("{bad"));
        assertStorageUnavailable(store.load("corrupt"));
    }

    @Test
    @DisplayName("删除事务调用 Redis 删除并完成")
    void deleteShouldRemoveKey() {
        when(redis.delete("lucidx:bff:login:state-1")).thenReturn(Mono.just(1L));

        StepVerifier.create(store.delete("state-1")).verifyComplete();
        verify(redis).delete("lucidx:bff:login:state-1");
    }
}
