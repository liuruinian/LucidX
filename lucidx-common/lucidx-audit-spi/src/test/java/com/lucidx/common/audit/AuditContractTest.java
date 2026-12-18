package com.lucidx.common.audit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("审计事件纯 Java 契约")
class AuditContractTest {

    private static final String ID = "8f4b5e8e-2c6d-4ad4-9f4c-5b1f0d2a8c11";
    private static final Instant NOW = Instant.parse("2026-12-18T09:30:00Z");

    @Test
    @DisplayName("合法事件：小写归一化 ID、元数据按 key 排序并不可变")
    void shouldNormalizeIdAndSortMetadata() {
        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("subjectHash", "a".repeat(64));
        metadata.put("count", "12");
        metadata.put("durationMs", "34");
        metadata.put("errorType", "ServiceException");
        metadata.put("reasonCode", "DUPLICATE");

        AuditEvent event = new AuditEvent(ID.toUpperCase(), AuditEvent.Source.SYSTEM, 8L, AuditEvent.Kind.SERVICE,
                "worker-1", "2002", "system:user:create", "USER", "3100", AuditEvent.Outcome.SUCCESS,
                NOW, "4bf92f3577b34da6a3ce929d0e0e4736", metadata);

        assertThat(event.eventId()).isEqualTo(ID);
        assertThat(event.tenantId()).isEqualTo(8L);
        assertThat(event.actorKind()).isEqualTo(AuditEvent.Kind.SERVICE);
        assertThat(event.actorId()).isEqualTo("worker-1");
        assertThat(event.actingBy()).isEqualTo("2002");
        assertThat(event.metadata().keySet())
                .containsExactly("count", "durationMs", "errorType", "reasonCode", "subjectHash");
        assertThatThrownBy(() -> event.metadata().put("count", "1"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("未知主体和空元数据是最小合法事件；trace 仅接受 16~36 位十六进制/短横线")
    void minimalEventAndTraceSanitizing() {
        AuditEvent event = new AuditEvent(ID, AuditEvent.Source.AUTH, null, AuditEvent.Kind.UNKNOWN,
                null, null, "auth:credential", "USER", null, AuditEvent.Outcome.FAILURE,
                NOW, null, Map.of());
        assertThat(event.tenantId()).isNull();
        assertThat(event.actorId()).isNull();
        assertThat(event.traceId()).isNull();

        assertThat(AuditEvent.positiveId("1")).isTrue();
        assertThat(AuditEvent.positiveId("9223372036854775807")).isTrue();
        assertThat(AuditEvent.positiveId("0")).isFalse();
        assertThat(AuditEvent.positiveId("-1")).isFalse();
        assertThat(AuditEvent.positiveId("abc")).isFalse();
        assertThat(AuditEvent.positiveId(null)).isFalse();
        assertThat(AuditEvent.trace("4bf92f3577b34da6a3ce929d0e0e4736")).hasSize(32);
        assertThat(AuditEvent.trace("abcdef1234567890")).hasSize(16);
        assertThat(AuditEvent.trace("short")).isNull();
        assertThat(AuditEvent.trace("zzzzzzzzzzzzzzzzzz")).isNull();
        assertThat(AuditActor.unknown(8L))
                .isEqualTo(new AuditActor(8L, AuditEvent.Kind.UNKNOWN, null, null, null));
    }

    @Test
    @DisplayName("拒绝非法事件 ID、缺失必填项、非正租户与空 actor/target 组合")
    void shouldRejectInvalidIdentifiers() {
        assertInvalid(() -> event(null, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null,
                null, "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event("not-a-uuid", AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null,
                null, "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event("1-1-1-1-1", AuditEvent.Source.AUTH, 8L));
        assertInvalid(() -> event(ID, null, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, null, null, null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                "auth:credential", "USER", null, null, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, null, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 0L, AuditEvent.Kind.UNKNOWN, null, null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.USER, null, null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.USER, "0", null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, "1001", null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.SERVICE, null, null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.SERVICE, "bad service", null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, "0",
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                null, "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                "bad operation", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                "auth:credential", null, null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                "auth:credential", "user", null, AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                "auth:credential", "USER", "0", AuditEvent.Outcome.SUCCESS, NOW, null, Map.of()));
        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, "bad trace", Map.of()));
    }

    @Test
    @DisplayName("白名单元数据逐类校验：摘要、数值、错误/原因码与未知 key")
    void shouldValidateMetadataAllowList() {
        assertValidMetadata(Map.of("subjectHash", "a".repeat(64), "tenantCodeHash", "b".repeat(64),
                "ipHash", "c".repeat(64), "uaHash", "d".repeat(64)));
        assertValidMetadata(Map.of("count", "0", "durationMs", "999999999999999999"));
        assertValidMetadata(Map.of("errorType", "IllegalStateException", "reasonCode", "E_DUPLICATE_1"));

        assertInvalidMetadata(Map.of("password", "secret"));
        assertInvalidMetadata(Map.of("subjectHash", "short"));
        assertInvalidMetadata(Map.of("count", "-1"));
        assertInvalidMetadata(Map.of("durationMs", "1.5"));
        assertInvalidMetadata(Map.of("errorType", "bad type"));
        assertInvalidMetadata(Map.of("reasonCode", ""));
    }

    @Test
    @DisplayName("元数据为 null 或超 8 项拒绝；null value 同样拒绝，不产生不可变包装")
    void shouldBoundMetadataSizeAndNullValue() {
        Map<String, String> nullValue = new HashMap<>();
        nullValue.put("reasonCode", null);
        assertInvalidMetadata(nullValue);

        assertInvalid(() -> event(ID, AuditEvent.Source.AUTH, 8L, AuditEvent.Kind.UNKNOWN, null, null,
                "auth:credential", "USER", null, AuditEvent.Outcome.SUCCESS, NOW, null, null));

        Map<String, String> tooMany = new TreeMap<>();
        for (int index = 0; index < 9; index++) tooMany.put("key" + index, "value");
        assertInvalidMetadata(tooMany);

        Map<String, String> eight = new TreeMap<>();
        for (int index = 0; index < 8; index++) eight.put("key" + index, "value");
        assertInvalidMetadata(eight);
    }

    private void assertValidMetadata(Map<String, String> metadata) {
        AuditEvent event = event(ID, AuditEvent.Source.BFF, 8L, AuditEvent.Kind.USER, "1001", null,
                "bff:login", "USER", "1001", AuditEvent.Outcome.SUCCESS, NOW, null, metadata);
        assertThat(event.metadata()).hasSameSizeAs(metadata);
    }

    private void assertInvalidMetadata(Map<String, String> metadata) {
        assertInvalid(() -> event(ID, AuditEvent.Source.SYSTEM, 8L, AuditEvent.Kind.USER, "1001", null,
                "system:user:create", "USER", "1001", AuditEvent.Outcome.SUCCESS, NOW, null, metadata));
    }

    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(RuntimeException.class);
    }

    private static AuditEvent event(String id, AuditEvent.Source source, Long tenant) {
        return event(id, source, tenant, AuditEvent.Kind.USER, "1001", null, "system:user:create",
                "USER", "1001", AuditEvent.Outcome.SUCCESS, NOW, null, Map.of());
    }

    private static AuditEvent event(String id, AuditEvent.Source source, Long tenantId, AuditEvent.Kind actorKind,
                                    String actorId, String actingBy, String operation, String targetType,
                                    String targetId, AuditEvent.Outcome outcome, Instant occurredAt, String traceId,
                                    Map<String, String> metadata) {
        return new AuditEvent(id, source, tenantId, actorKind, actorId, actingBy, operation, targetType,
                targetId, outcome, occurredAt, traceId, metadata);
    }
}
