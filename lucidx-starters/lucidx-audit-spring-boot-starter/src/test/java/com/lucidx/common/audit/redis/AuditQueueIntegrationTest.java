package com.lucidx.common.audit.redis;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.core.ServiceException;
import com.lucidx.test.support.container.LxRedisContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DisplayName("审计 Redis 持久队列与中继")
class AuditQueueIntegrationTest {

    private LettuceConnectionFactory factory;
    private ReactiveStringRedisTemplate reactive;
    private StringRedisTemplate blocking;
    private AuditProperties properties;

    private static LettuceConnectionFactory newFactory() {
        LxRedisContainer.get();
        LettuceConnectionFactory created = new LettuceConnectionFactory(LxRedisContainer.host(), LxRedisContainer.port());
        created.afterPropertiesSet();
        return created;
    }

    private static AuditEvent event(AuditEvent.Source source, String operation) {
        return new AuditEvent(UUID.randomUUID().toString(), source, 8L, AuditEvent.Kind.USER, "1001", null,
            operation, "USER", "1001", AuditEvent.Outcome.SUCCESS, Instant.now(), null,
            Map.of("reasonCode", "SUCCESS"));
    }

    @BeforeEach
    void setUp() {
        factory = newFactory();
        reactive = new ReactiveStringRedisTemplate(factory);
        blocking = new StringRedisTemplate(factory);
        blocking.afterPropertiesSet();
        clearStreams();
        properties = new AuditProperties();
        properties.setSource(AuditEvent.Source.BFF);
        properties.setDurabilityConfirmed(true);
        properties.setMaxPending(10);
    }

    @AfterEach
    void tearDown() {
        if (blocking != null) {
            clearStreams();
        }
        if (factory != null) {
            factory.destroy();
        }
    }

    @Test
    @DisplayName("未确认事件写入 Redis Stream，断开客户端重连后仍可重新读取")
    void pendingEventsShouldSurviveReconnect() {
        ReactiveAuditQueue queue = new ReactiveAuditQueue(reactive, properties);
        AuditEvent first = event(AuditEvent.Source.BFF, "bff:login");
        AuditEvent second = event(AuditEvent.Source.BFF, "bff:refresh");
        queue.append(first).block();
        queue.append(second).block();

        factory.destroy();
        factory = newFactory();
        blocking = new StringRedisTemplate(factory);
        blocking.afterPropertiesSet();
        ReactiveAuditQueue reconnected = new ReactiveAuditQueue(new ReactiveStringRedisTemplate(factory), properties);

        List<ReactiveAuditQueue.Pending> pending = reconnected.pending().collectList().block();
        assertThat(pending).extracting(item -> item.event().eventId())
            .containsExactly(first.eventId(), second.eventId());
        assertThat(pending).extracting(item -> item.event().operation())
            .containsExactly("bff:login", "bff:refresh");
    }

    @Test
    @DisplayName("队列达到上限拒绝新事件且不静默裁剪旧事件；持久化未确认时拒绝写入")
    void queueShouldRejectOverflowAndUnconfirmedDurability() {
        properties.setMaxPending(1);
        ReactiveAuditQueue queue = new ReactiveAuditQueue(reactive, properties);
        AuditEvent first = event(AuditEvent.Source.BFF, "bff:login");
        AuditEvent second = event(AuditEvent.Source.BFF, "bff:refresh");

        queue.append(first).block();
        StepVerifier.create(queue.append(second))
            .expectErrorSatisfies(error -> {
                assertThat(error).isInstanceOf(ServiceException.class);
                assertThat(error.getMessage()).contains("队列已满");
            })
            .verify();
        assertThat(queue.pending().collectList().block())
            .extracting(item -> item.event().eventId()).containsExactly(first.eventId());

        properties.setDurabilityConfirmed(false);
        StepVerifier.create(queue.append(event(AuditEvent.Source.BFF, "bff:logout")))
            .expectErrorSatisfies(error -> {
                assertThat(error).isInstanceOf(ServiceException.class);
                assertThat(error.getMessage()).contains("Redis 审计持久化未确认");
            })
            .verify();
        assertThat(streamSize(AuditEvent.Source.BFF)).isEqualTo(1L);
    }

    @Test
    @DisplayName("发送源与事件来源必须一致，且只有确认持久化后才允许入队")
    void queueShouldValidateSourceAndDurability() {
        ReactiveAuditQueue queue = new ReactiveAuditQueue(reactive, properties);
        AuditEvent wrongSource = event(AuditEvent.Source.AUTH, "auth:credential");

        StepVerifier.create(queue.append(wrongSource))
            .expectErrorSatisfies(error -> {
                assertThat(error).isInstanceOf(ServiceException.class);
                assertThat(error.getMessage()).contains("审计发送源不匹配");
            })
            .verify();

        properties.setDurabilityConfirmed(false);
        StepVerifier.create(queue.append(event(AuditEvent.Source.BFF, "bff:login")))
            .expectErrorSatisfies(error -> {
                assertThat(error).isInstanceOf(ServiceException.class);
                assertThat(error.getMessage()).contains("Redis 审计持久化未确认");
            })
            .verify();
        assertThat(streamSize(AuditEvent.Source.BFF)).isZero();
    }

    @Test
    @DisplayName("中继至少一次投递：失败或 ACK 丢失保留条目，重试成功后才清理")
    void relayShouldRetainUntilAcknowledged() {
        ReactiveAuditQueue queue = new ReactiveAuditQueue(reactive, properties);
        AuditEvent first = event(AuditEvent.Source.BFF, "bff:login");
        AuditEvent second = event(AuditEvent.Source.BFF, "bff:refresh");
        queue.append(first).block();
        queue.append(second).block();

        Set<String> droppedAck = ConcurrentHashMap.newKeySet();
        List<String> confirmed = new CopyOnWriteArrayList<>();
        AuditDelivery delivery = item -> {
            confirmed.add(item.eventId());
            if (item.eventId().equals(second.eventId()) && droppedAck.add(item.eventId())) {
                return Mono.error(new IllegalStateException("ack lost"));
            }
            return Mono.empty();
        };
        AuditRelay relay = new AuditRelay(queue, delivery);

        assertThat(relay.drain().block()).isEqualTo(1);
        List<ReactiveAuditQueue.Pending> retained = queue.pending().collectList().block();
        assertThat(retained).extracting(item -> item.event().eventId()).containsExactly(second.eventId());
        assertThat(confirmed).containsExactly(first.eventId(), second.eventId());

        assertThat(relay.drain().block()).isEqualTo(1);
        assertThat(queue.pending().collectList().block()).isEmpty();
        assertThat(confirmed).containsExactly(first.eventId(), second.eventId(), second.eventId());
        assertThat(streamSize(AuditEvent.Source.BFF)).isZero();
    }

    @Test
    @DisplayName("同步发布器供 Auth 使用：写入同一持久 Stream，满队列与未确认持久化均失败关闭")
    void syncPublisherShouldUseSameDurableStream() {
        properties.setSource(AuditEvent.Source.AUTH);
        properties.setMaxPending(1);
        SyncAuditPublisher publisher = new SyncAuditPublisher(blocking, properties);
        AuditEvent first = event(AuditEvent.Source.AUTH, "auth:credential");

        publisher.append(first);
        assertThat(streamSize(AuditEvent.Source.AUTH)).isEqualTo(1L);

        assertThatThrownBy(() -> publisher.append(event(AuditEvent.Source.AUTH, "auth:credential")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("队列已满");
        assertThat(streamSize(AuditEvent.Source.AUTH)).isEqualTo(1L);

        properties.setDurabilityConfirmed(false);
        assertThatThrownBy(() -> publisher.append(event(AuditEvent.Source.AUTH, "auth:credential")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("Redis 审计持久化未确认");
    }

    @Test
    void concurrentReplicasCannotSendTheSameBatchAndCancellationReleasesOwnership() {
        var first = new ReactiveAuditQueue(reactive, properties);
        var other = new ReactiveAuditQueue(reactive, properties);
        var pending = event(AuditEvent.Source.BFF, "bff:login");
        first.append(pending).block();
        var entered = Sinks.<Boolean>one();
        var holding = new AuditRelay(first, item -> {
            entered.tryEmitValue(true);
            return Mono.never();
        });
        var deliveries = new CopyOnWriteArrayList<String>();
        var contender = new AuditRelay(other, item -> {
            deliveries.add(item.eventId());
            return Mono.empty();
        });

        var running = holding.drain().subscribe();
        try {
            assertThat(entered.asMono().block(Duration.ofSeconds(3))).isTrue();
            assertThat(contender.drain().block()).isZero();
            assertThat(deliveries).isEmpty();
            assertThat(streamSize(AuditEvent.Source.BFF)).isOne();
        } finally {
            running.dispose();
        }

        org.awaitility.Awaitility.await()
            .atMost(Duration.ofSeconds(3))
            .untilAsserted(() -> assertThat(contender.drain().block()).isOne());
        assertThat(deliveries).containsExactly(pending.eventId());
    }

    @Test
    void malformedPayloadIsQuarantinedWithoutBlockingOtherEvents() {
        var queue = new ReactiveAuditQueue(reactive, properties);
        blocking.opsForStream().add(queue.key(), Map.of("event", "malformed"));
        var valid = event(AuditEvent.Source.BFF, "bff:login");
        queue.append(valid).block();
        var received = new CopyOnWriteArrayList<String>();
        var relay = new AuditRelay(queue, item -> {
            received.add(item.eventId());
            return Mono.empty();
        });

        assertThat(relay.drain().block()).isOne();

        assertThat(received).containsExactly(valid.eventId());
        assertThat(streamSize(AuditEvent.Source.BFF)).isZero();
        assertThat(blocking.opsForStream().size(queue.key() + ":dead")).isOne();
    }

    @Test
    void staleAcknowledgmentAndReleaseCannotRemoveAnotherReplicasWork() {
        var queue = new ReactiveAuditQueue(reactive, properties);
        queue.append(event(AuditEvent.Source.BFF, "bff:login")).block();
        var relay = new AuditRelay(queue, item -> reactive.opsForValue()
            .set(queue.key() + ":lease", "successor", Duration.ofSeconds(10))
            .then());

        assertThatThrownBy(() -> relay.drain().block()).hasMessageContaining("租约");

        assertThat(streamSize(AuditEvent.Source.BFF)).isOne();
        assertThat(blocking.opsForValue().get(queue.key() + ":lease")).isEqualTo("successor");
    }

    @Test
    void exhaustedEventRemainsDurableAndReplayIsAtomicAndIdempotent() {
        properties.setMaxPending(1);
        properties.setMaxAttempts(2);
        var queue = new ReactiveAuditQueue(reactive, properties);
        var failed = event(AuditEvent.Source.BFF, "bff:logout");
        queue.append(failed).block();
        var relay = new AuditRelay(queue, item -> Mono.error(new IllegalStateException("lost ack")));

        assertThat(relay.drain().block()).isZero();
        assertThat(streamSize(AuditEvent.Source.BFF)).isOne();
        assertThat(relay.drain().block()).isZero();

        var dead = queue.key() + ":dead";
        assertThat(streamSize(AuditEvent.Source.BFF)).isZero();
        var entries = blocking.opsForStream().range(dead, org.springframework.data.domain.Range.unbounded());
        assertThat(entries).hasSize(1);
        assertThat(entries.getFirst().getValue()).containsEntry("reason", "RETRY_EXHAUSTED");
        assertThat(relay.drain().block()).isZero();
        assertThat(relay.pending()).isZero();
        assertThat(relay.dead()).isOne();
        assertThat(blocking.opsForHash().size(queue.key() + ":attempts")).isZero();
        assertThatThrownBy(() -> queue.append(failed).block()).isInstanceOf(ServiceException.class);

        String id = entries.getFirst().getId().getValue();
        assertThat(queue.replayDead(id).block()).isTrue();
        assertThat(queue.replayDead(id).block()).isFalse();
        assertThat(blocking.opsForStream().size(dead)).isZero();
        assertThat(queue.pending().single().block().event()).isEqualTo(failed);
        assertThat(relay.errorCount()).isEqualTo(2);
        assertThat(relay.confirmedCount()).isZero();
        assertThat(new AuditRelay(queue, item -> Mono.empty()).drain().block()).isOne();
    }

    @Test
    void deliveryBatchIsBoundedAndExternalPartialAcknowledgmentsRetainMissingEntries() {
        properties.setBatchSize(2);
        var queue = new ReactiveAuditQueue(reactive, properties);
        var first = event(AuditEvent.Source.BFF, "bff:login");
        var second = event(AuditEvent.Source.BFF, "bff:logout");
        var third = event(AuditEvent.Source.BFF, "bff:refresh");
        for (var current : List.of(first, second, third)) {
            queue.append(current).block();
        }
        var batches = new CopyOnWriteArrayList<List<AuditEvent>>();
        var relay = new AuditRelay(queue, new AuditDelivery() {
            @Override
            public Mono<Void> confirm(AuditEvent item) {
                throw new AssertionError("应合并发送");
            }

            @Override
            public Mono<List<String>> confirmBatch(List<AuditEvent> events) {
                batches.add(events);
                return Mono.just(List.of(first.eventId()));
            }
        });

        assertThat(relay.drain().block()).isOne();

        assertThat(batches).containsExactly(List.of(first, second));
        assertThat(queue.pending().map(ReactiveAuditQueue.Pending::event).collectList().block())
            .containsExactly(second, third);
        assertThatThrownBy(() -> properties.setBatchSize(51)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> properties.setMaxAttempts(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> queue.replayDead("1; invalid")).isInstanceOf(IllegalArgumentException.class);
    }

    private void clearStreams() {
        for (var source : List.of(AuditEvent.Source.AUTH, AuditEvent.Source.BFF)) {
            String key = AuditRedisScripts.key(source);
            blocking.delete(List.of(key, key + ":lease", key + ":attempts", key + ":dead", key + ":epoch"));
        }
    }

    private long streamSize(AuditEvent.Source source) {
        Long size = blocking.opsForStream().size(AuditRedisScripts.key(source));
        return size == null ? 0 : size;
    }
}
