package com.lucidx.common.audit;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import com.lucidx.common.audit.AuditEvent.Kind;
import com.lucidx.common.audit.AuditEvent.Outcome;
import com.lucidx.common.audit.AuditEvent.Source;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("审计事件安全契约")
class AuditEventTest {

	static final String EVENT_ID = "8f4b5e8e-2c6d-4ad4-9f4c-5b1f0d2a8c11";
	static final Instant OCCURRED = Instant.parse("2026-12-18T09:30:00.123Z");

	static AuditEvent event(Source source, Long tenantId, String operation, Outcome outcome) {
		return event(EVENT_ID, source, tenantId, operation, outcome, Map.of("reasonCode", "SUCCESS"));
	}

	static AuditEvent event(String id, Source source, Long tenantId, String operation,
			Outcome outcome, Map<String, String> metadata) {
		return new AuditEvent(id, source, tenantId, Kind.USER, "1001", "2002", operation,
			"USER", "3100", outcome, OCCURRED, "4bf92f3577b34da6a3ce929d0e0e4736", metadata);
	}

	@Test
	@DisplayName("摘要与编码顺序稳定，元数据按 key 排序且不可变")
	void digestAndEncodingShouldBeStable() {
		Map<String, String> first = new LinkedHashMap<>();
		first.put("durationMs", "12");
		first.put("errorType", "ServiceException");
		Map<String, String> second = new LinkedHashMap<>();
		second.put("errorType", "ServiceException");
		second.put("durationMs", "12");

		AuditEvent left = event(EVENT_ID, Source.SYSTEM, 8L, "system:user:create", Outcome.FAILURE, first);
		AuditEvent right = event(EVENT_ID, Source.SYSTEM, 8L, "system:user:create", Outcome.FAILURE, second);

		assertThat(AuditJson.digest(left)).isEqualTo(AuditJson.digest(right));
		assertThat(left.metadata().keySet()).containsExactly("durationMs", "errorType");
		assertThatThrownBy(() -> left.metadata().put("count", "1"))
			.isInstanceOf(UnsupportedOperationException.class);
		assertThat(AuditJson.encode(left)).isEqualTo(AuditJson.encode(right));
		assertThat(AuditJson.decode(AuditJson.encode(left))).isEqualTo(left);
	}

	@Test
	@DisplayName("内容变化会改变摘要，事件 ID 大小写归一化为小写")
	void digestShouldChangeWithContent() {
		AuditEvent original = event(Source.SYSTEM, 8L, "system:user:create", Outcome.SUCCESS);
		AuditEvent changed = event(EVENT_ID, Source.SYSTEM, 8L, "system:user:create", Outcome.FAILURE,
			Map.of("reasonCode", "SUCCESS"));
		AuditEvent upper = event(EVENT_ID.toUpperCase(), Source.SYSTEM, 8L, "system:user:create",
			Outcome.SUCCESS, Map.of("reasonCode", "SUCCESS"));

		assertThat(AuditJson.digest(original)).isNotEqualTo(AuditJson.digest(changed));
		assertThat(upper.eventId()).isEqualTo(EVENT_ID);
		assertThat(AuditJson.digest(upper)).isEqualTo(AuditJson.digest(original));
	}

	@Test
	@DisplayName("固定审计摘要向量防止 Jackson 2 兼容迁移改变存量摘要")
	void digestShouldMatchStoredCompatibilityVector() {
		AuditEvent event = event(EVENT_ID, Source.SYSTEM, 8L, "system:user:create", Outcome.SUCCESS,
			Map.of("reasonCode", "SUCCESS"));

		assertThat(AuditJson.digest(event))
			.isEqualTo("b65c7fe22908e39e05802023e957502dc02cc74e4873a1e349e51a7647a6d769");
	}

	@Test
	@DisplayName("白名单元数据：拒绝敏感字段、非法摘要、过多键和非法取值")
	void metadataShouldRejectUnsafeEntries() {
		assertThatThrownBy(() -> event(EVENT_ID, Source.AUTH, 8L, "auth:credential", Outcome.FAILURE,
			Map.of("password", "secret")))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> event(EVENT_ID, Source.BFF, 8L, "bff:login", Outcome.FAILURE,
			Map.of("subjectHash", "not-a-sha256")))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> event(EVENT_ID, Source.SYSTEM, 8L, "system:user:create", Outcome.SUCCESS,
			Map.of("reasonCode", "has space")))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> event(EVENT_ID, Source.SYSTEM, 8L, "system:user:create", Outcome.SUCCESS,
			Map.of("reasonCode", "")))
			.isInstanceOf(IllegalArgumentException.class);

		Map<String, String> tooMany = new TreeMap<>();
		for (int index = 0; index < 9; index++) {
			tooMany.put("key" + index, "value");
		}
		assertThatThrownBy(() -> event(EVENT_ID, Source.SYSTEM, 8L, "system:user:create",
			Outcome.SUCCESS, tooMany))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("策略元数据仅接受合法采样率、保留期与归档策略")
	void policyMetadataShouldBeStrict() {
		assertThat(event(EVENT_ID, Source.SYSTEM, 8L, "system:user:detail", Outcome.SUCCESS,
			Map.of("sampleRate", "100", "retentionDays", "90", "archivePolicy", "HASH_CHAIN"))
			.metadata()).containsEntry("archivePolicy", "HASH_CHAIN");
		assertThatThrownBy(() -> event(EVENT_ID, Source.SYSTEM, 8L, "system:user:detail", Outcome.SUCCESS,
			Map.of("sampleRate", "101"))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> event(EVENT_ID, Source.SYSTEM, 8L, "system:user:detail", Outcome.SUCCESS,
			Map.of("retentionDays", "0"))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> event(EVENT_ID, Source.SYSTEM, 8L, "system:user:detail", Outcome.SUCCESS,
			Map.of("archivePolicy", "UNKNOWN"))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("拒绝非法 ID、租户、操作符、对象类型与主体组合")
	void identityFieldsShouldBeStrict() {
		assertThatThrownBy(() -> event("1-1-1-1-1", Source.SYSTEM, 8L, "system:user:create",
			Outcome.SUCCESS, Map.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> event(EVENT_ID, Source.SYSTEM, 0L, "system:user:create",
			Outcome.SUCCESS, Map.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> event(EVENT_ID, Source.SYSTEM, 8L, "system user",
			Outcome.SUCCESS, Map.of())).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AuditEvent(EVENT_ID, Source.SYSTEM, 8L, Kind.UNKNOWN, "1001",
			null, "system:user:create", "USER", "3100", Outcome.SUCCESS, OCCURRED, null, Map.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AuditEvent(EVENT_ID, Source.SYSTEM, 8L, Kind.SERVICE, "bad service",
			null, "system:user:create", "USER", "3100", Outcome.SUCCESS, OCCURRED, null, Map.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AuditEvent(EVENT_ID, Source.SYSTEM, 8L, Kind.USER, "1001",
			null, "system:user:create", "user", "3100", Outcome.SUCCESS, OCCURRED, null, Map.of()))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new AuditEvent(EVENT_ID, Source.SYSTEM, 8L, Kind.USER, "1001",
			"not-an-id", "system:user:create", "USER", "3100", Outcome.SUCCESS, OCCURRED, null, Map.of()))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("trace 只保留合法格式；超长或损坏的编码被拒绝")
	void traceAndDecodeShouldBeBounded() {
		assertThat(AuditEvent.trace("4bf92f3577b34da6a3ce929d0e0e4736")).hasSize(32);
		assertThat(AuditEvent.trace("not-a-trace")).isNull();
		assertThat(AuditEvent.trace(null)).isNull();

		assertThatThrownBy(() -> AuditJson.decode("{broken")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AuditJson.decode("x".repeat(8193))).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AuditJson.decode(null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void decodeRetainsParsingCauseAndReturnsAFixedMessage() {
		assertThatThrownBy(() -> AuditJson.decode("{invalid-marker"))
			.isInstanceOf(IllegalArgumentException.class)
			.hasCauseInstanceOf(java.io.IOException.class)
			.hasMessage("审计事件格式不正确");
	}
}
