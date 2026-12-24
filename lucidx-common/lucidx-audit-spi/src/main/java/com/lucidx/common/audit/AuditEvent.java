package com.lucidx.common.audit;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 审计载荷严格白名单，只携带身份、对象主键和安全摘要，不保存请求或凭据。
 */
public record AuditEvent(String eventId, Source source, Long tenantId, Kind actorKind, String actorId,
						String actingBy, String operation, String targetType, String targetId,
						Outcome outcome, Instant occurredAt, String traceId, Map<String, String> metadata) {
	private static final Set<String> HASHES = Set.of("subjectHash", "tenantCodeHash", "ipHash", "uaHash");

	public AuditEvent {
		if (eventId == null || !UUID.fromString(eventId).toString().equalsIgnoreCase(eventId)) {
			invalid();
		}
		eventId = eventId.toLowerCase(java.util.Locale.ROOT);
		Objects.requireNonNull(source);
		Objects.requireNonNull(actorKind);
		Objects.requireNonNull(outcome);
		Objects.requireNonNull(occurredAt);
		if (tenantId != null && tenantId <= 0) {
			invalid();
		}
		if (actorKind == Kind.USER && !positiveId(actorId)) {
			invalid();
		}
		if (actorKind == Kind.UNKNOWN && actorId != null) {
			invalid();
		}
		if (actorKind == Kind.SERVICE && (actorId == null || !actorId.matches("[a-zA-Z0-9._:-]{1,64}"))) {
			invalid();
		}
		if (actingBy != null && !positiveId(actingBy)) {
			invalid();
		}
		if (operation == null || !operation.matches("[a-zA-Z0-9._:-]{1,128}")) {
			invalid();
		}
		if (targetType == null || !targetType.matches("[A-Z_]{1,32}")) {
			invalid();
		}
		if (targetId != null && !positiveId(targetId)) {
			invalid();
		}
		if (traceId != null && !traceId.matches("[0-9a-fA-F-]{16,36}")) {
			invalid();
		}
		if (metadata == null || metadata.size() > 8) {
			invalid();
		}
		for (Map.Entry<String, String> entry : metadata.entrySet()) {
			String key = entry.getKey(), value = entry.getValue();
			if (value == null) {
				invalid();
			}
			if (HASHES.contains(key)) {
				if (!value.matches("[0-9a-f]{64}")) {
					invalid();
				}
			}
			else if (Set.of("count", "durationMs", "sampleRate", "retentionDays").contains(key)) {
				if (!value.matches("[0-9]{1,18}")) {
					invalid();
				}
				if (key.equals("sampleRate") && Integer.parseInt(value) > 100) {
					invalid();
				}
				if (key.equals("retentionDays") && (Integer.parseInt(value) < 1
						|| Integer.parseInt(value) > 3650)) {
					invalid();
				}
			}
			else if (key.equals("errorType") || key.equals("reasonCode")) {
				if (!value.matches("[a-zA-Z0-9_$]{1,64}")) {
					invalid();
				}
			}
			else if (key.equals("archivePolicy")) {
				if (!"NONE".equals(value) && !"HASH_CHAIN".equals(value)) {
					invalid();
				}
			}
			else {
				invalid();
			}
		}
		metadata = java.util.Collections.unmodifiableMap(new TreeMap<>(metadata));
	}

	public static boolean positiveId(String id) {
		return id != null && id.matches("[1-9][0-9]{0,18}");
	}

	public static String trace(String value) {
		return value != null && value.matches("[0-9a-fA-F-]{16,36}") ? value : null;
	}

	private static void invalid() {
		throw new IllegalArgumentException("审计事件不符合安全契约");
	}

	public enum Source {SYSTEM, AUTH, BFF}

	public enum Kind {USER, SERVICE, UNKNOWN}

	public enum Outcome {SUCCESS, FAILURE}
}
