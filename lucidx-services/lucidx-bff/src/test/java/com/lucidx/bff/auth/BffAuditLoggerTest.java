package com.lucidx.bff.auth;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.audit.redis.ReactiveAuditQueue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("BFF 审计事件")
class BffAuditLoggerTest {

    private static final String TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";

    @Test
    @DisplayName("登录成功事件只记录摘要与关联主键，不落账号、IP 或 User-Agent 明文")
    void persistShouldHashRequestMetadata() {
        BffRequestService requestService = mock(BffRequestService.class);
        ReactiveAuditQueue queue = mock(ReactiveAuditQueue.class);
        when(queue.append(any())).thenReturn(Mono.empty());
        BffAuditLogger logger = new BffAuditLogger(requestService, queue);

        StepVerifier.create(logger.persist("LOGIN", 8L, "acme", "alice", "1001",
                        "203.0.113.9", "AuditAgent/1.0", "SUCCESS", TRACE))
                .verifyComplete();

        AuditEvent event = captured(queue);
        assertThat(event.source()).isEqualTo(AuditEvent.Source.BFF);
        assertThat(event.operation()).isEqualTo("bff:login");
        assertThat(event.tenantId()).isEqualTo(8L);
        assertThat(event.actorKind()).isEqualTo(AuditEvent.Kind.USER);
        assertThat(event.actorId()).isEqualTo("1001");
        assertThat(event.targetType()).isEqualTo("USER");
        assertThat(event.targetId()).isEqualTo("1001");
        assertThat(event.outcome()).isEqualTo(AuditEvent.Outcome.SUCCESS);
        assertThat(event.traceId()).isEqualTo(TRACE);
        assertThat(event.metadata())
                .containsEntry("subjectHash", AuditJson.hash("acme|alice"))
                .containsEntry("tenantCodeHash", AuditJson.hash("acme"))
                .containsEntry("ipHash", AuditJson.hash("203.0.113.9"))
                .containsEntry("uaHash", AuditJson.hash("AuditAgent/1.0"))
                .containsEntry("reasonCode", "SUCCESS");
        String encoded = AuditJson.encode(event);
        assertThat(encoded).doesNotContain("alice").doesNotContain("203.0.113.9")
                .doesNotContain("AuditAgent/1.0");
    }

    @Test
    @DisplayName("登录失败且未确认用户时角色未知、目标为空；非法 traceId 被丢弃")
    void failureEventShouldDropInvalidActorAndTrace() {
        BffRequestService requestService = mock(BffRequestService.class);
        ReactiveAuditQueue queue = mock(ReactiveAuditQueue.class);
        when(queue.append(any())).thenReturn(Mono.empty());
        BffAuditLogger logger = new BffAuditLogger(requestService, queue);

        StepVerifier.create(logger.persist("login", null, "acme", "alice", null,
                        "127.0.0.1", null, "INVALID_CREDENTIALS", "bad trace"))
                .verifyComplete();

        AuditEvent event = captured(queue);
        assertThat(event.tenantId()).isNull();
        assertThat(event.actorKind()).isEqualTo(AuditEvent.Kind.UNKNOWN);
        assertThat(event.actorId()).isNull();
        assertThat(event.targetId()).isNull();
        assertThat(event.outcome()).isEqualTo(AuditEvent.Outcome.FAILURE);
        assertThat(event.traceId()).isNull();
        assertThat(event.metadata()).containsEntry("reasonCode", "INVALID_CREDENTIALS");
    }

    @Test
    @DisplayName("审计源入队失败返回错误流，供登录流程失败关闭")
    void queueFailureShouldPropagate() {
        BffRequestService requestService = mock(BffRequestService.class);
        ReactiveAuditQueue queue = mock(ReactiveAuditQueue.class);
        when(queue.append(any())).thenReturn(Mono.error(new IllegalStateException("queue full")));
        BffAuditLogger logger = new BffAuditLogger(requestService, queue);

        StepVerifier.create(logger.persist("LOGIN", 8L, "acme", "alice", "1001",
                        "127.0.0.1", "agent", "SUCCESS", TRACE))
                .expectErrorSatisfies(error -> assertThat(error).hasMessage("queue full"))
                .verify();
    }

    private static AuditEvent captured(ReactiveAuditQueue queue) {
        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(queue).append(captor.capture());
        return captor.getValue();
    }
}
