package com.lucidx.common.audit.redis;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.core.ServiceException;
import com.lucidx.test.support.container.LxRedisContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers(disabledWithoutDocker = true)
@DisplayName("审计 Redis 持久队列与中继")
class AuditQueueIntegrationTest {

    private LettuceConnectionFactory factory;
    private ReactiveStringRedisTemplate reactive;
    private StringRedisTemplate blocking;
    private AuditProperties properties;

    @BeforeEach
    void setUp() {
        factory = newFactory();
        reactive = new ReactiveStringRedisTemplate(factory);
        blocking = new StringRedisTemplate(factory);
        blocking.afterPropertiesSet();
        blocking.delete(List.of(AuditRedisScripts.key(AuditEvent.Source.BFF), AuditRedisScripts.key(AuditEvent.Source.AUTH)));
        properties = new AuditProperties();
        properties.setSource(AuditEvent.Source.BFF);
        properties.setDurabilityConfirmed(true);
        properties.setMaxPending(10);
    }

    @AfterEach
    void tearDown() {
        if (blocking != null) blocking.delete(List.of(AuditRedisScripts.key(AuditEvent.Source.BFF), AuditRedisScripts.key(AuditEvent.Source.AUTH)));
        if (factory != null) factory.destroy();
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

    private long streamSize(AuditEvent.Source source) {
        Long size = blocking.opsForStream().size(AuditRedisScripts.key(source));
        return size == null ? 0 : size;
    }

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
}
