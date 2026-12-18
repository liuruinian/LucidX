package com.lucidx.auth.audit;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.audit.redis.SyncAuditPublisher;
import com.lucidx.common.core.context.TraceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@DisplayName("认证服务审计事件")
class AuthAuditServiceTest {

    private static final String TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";

    @AfterEach
    void clearTrace() {
        TraceContext.clear();
    }

    @Test
    @DisplayName("登录成功：只携带主体摘要、租户编码摘要和原因码，不写入账号或密码")
    void successShouldEmitHashedIdentityOnly() {
        SyncAuditPublisher publisher = mock(SyncAuditPublisher.class);
        AuthAuditService service = new AuthAuditService(publisher);
        TraceContext.set(TRACE);

        service.credential(8L, "1001", "acme", "alice", true, "SUCCESS");

        AuditEvent event = capture(publisher);
        assertThat(event.source()).isEqualTo(AuditEvent.Source.AUTH);
        assertThat(event.tenantId()).isEqualTo(8L);
        assertThat(event.actorKind()).isEqualTo(AuditEvent.Kind.USER);
        assertThat(event.actorId()).isEqualTo("1001");
        assertThat(event.targetType()).isEqualTo("USER");
        assertThat(event.targetId()).isEqualTo("1001");
        assertThat(event.operation()).isEqualTo("auth:credential");
        assertThat(event.outcome()).isEqualTo(AuditEvent.Outcome.SUCCESS);
        assertThat(event.traceId()).isEqualTo(TRACE);
        assertThat(event.metadata())
                .containsEntry("subjectHash", AuditJson.hash("acme|alice"))
                .containsEntry("tenantCodeHash", AuditJson.hash("acme"))
                .containsEntry("reasonCode", "SUCCESS")
                .doesNotContainValue("alice")
                .doesNotContainValue("acme");
        assertThat(AuditJson.encode(event)).doesNotContain("alice");
    }

    @Test
    @DisplayName("登录失败：未确定租户和用户时不伪造主体，原因码保留在元数据")
    void failureShouldEmitUnknownActorWithoutLandingTenantIds() {
        SyncAuditPublisher publisher = mock(SyncAuditPublisher.class);
        AuthAuditService service = new AuthAuditService(publisher);

        service.credential(null, null, null, "alice", false, "INVALID_CREDENTIALS");

        AuditEvent event = capture(publisher);
        assertThat(event.tenantId()).isNull();
        assertThat(event.actorKind()).isEqualTo(AuditEvent.Kind.UNKNOWN);
        assertThat(event.actorId()).isNull();
        assertThat(event.targetId()).isNull();
        assertThat(event.outcome()).isEqualTo(AuditEvent.Outcome.FAILURE);
        assertThat(event.traceId()).isNull();
        assertThat(event.metadata())
                .containsEntry("subjectHash", AuditJson.hash("|alice"))
                .containsEntry("tenantCodeHash", AuditJson.hash(null))
                .containsEntry("reasonCode", "INVALID_CREDENTIALS");
    }

    @Test
    @DisplayName("成功结果但用户 ID 非法时降级为未知主体；源写入失败向上抛出以失败关闭")
    void invalidUserAndPublisherFailureShouldBeExplicit() {
        SyncAuditPublisher publisher = mock(SyncAuditPublisher.class);
        AuthAuditService service = new AuthAuditService(publisher);

        service.credential(8L, "0", "acme", "alice", true, "SUCCESS");
        AuditEvent event = capture(publisher);
        assertThat(event.actorKind()).isEqualTo(AuditEvent.Kind.UNKNOWN);
        assertThat(event.actorId()).isNull();
        assertThat(event.targetId()).isNull();

        doThrow(new IllegalStateException("redis unavailable")).when(publisher).append(org.mockito.ArgumentMatchers.any());
        assertThatThrownBy(() -> service.emit(8L, "1001", "auth:logout", true,
                Map.of("reasonCode", "SUCCESS")))
                .isInstanceOf(IllegalStateException.class);
    }

    private static AuditEvent capture(SyncAuditPublisher publisher) {
        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(publisher).append(captor.capture());
        return captor.getValue();
    }
}
