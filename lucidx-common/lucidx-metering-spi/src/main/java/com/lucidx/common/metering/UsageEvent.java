package com.lucidx.common.metering;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/** 租户用量事件；subjectId 仅用于受控归因，字符串表示必须脱敏。 */
public record UsageEvent(String eventId, long tenantId, Instant occurredAt, String metricCode,
		BigDecimal quantity, String unit, String source, @Nullable String subjectId) {

	private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");

	private static final Pattern UNIT = Pattern.compile("[a-z][a-z0-9_./-]{0,31}");

	public UsageEvent {
		eventId = requireUuid(eventId);
		if (tenantId <= 0) {
			throw new IllegalArgumentException("tenantId 必须大于 0");
		}
		occurredAt = requireNonNull(occurredAt, "occurredAt");
		metricCode = requireCode(metricCode, "metricCode");
		if (quantity == null || quantity.signum() <= 0) {
			throw new IllegalArgumentException("quantity 必须大于 0");
		}
		unit = requireUnit(unit);
		source = requireCode(source, "source");
		if (subjectId != null) {
			subjectId = requireSubject(subjectId);
		}
	}

	static String requireUuid(String value) {
		if (value == null) {
			throw new IllegalArgumentException("eventId 不能为空");
		}
		try {
			String normalized = UUID.fromString(value).toString();
			if (!normalized.equalsIgnoreCase(value)) {
				throw new IllegalArgumentException("eventId 必须是规范 UUID");
			}
			return normalized;
		}
		catch (IllegalArgumentException invalid) {
			throw new IllegalArgumentException("eventId 必须是规范 UUID", invalid);
		}
	}

	static String requireCode(String value, String field) {
		if (value == null || !CODE.matcher(value).matches()) {
			throw new IllegalArgumentException(field + "必须是大写字母、数字或下划线");
		}
		return value;
	}

	static <T> T requireNonNull(T value, String field) {
		if (value == null) {
			throw new IllegalArgumentException(field + "不能为空");
		}
		return value;
	}

	private static String requireUnit(String value) {
		if (value == null || !UNIT.matcher(value).matches()) {
			throw new IllegalArgumentException("unit 格式无效");
		}
		return value;
	}

	private static String requireSubject(String value) {
		String normalized = value.trim();
		if (normalized.isEmpty() || normalized.length() > 128
				|| normalized.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("subjectId 长度或格式无效");
		}
		return normalized;
	}

	@Override
	public String toString() {
		return "UsageEvent[eventId=" + this.eventId + ", tenantId=" + this.tenantId + ", occurredAt="
			+ this.occurredAt + ", metricCode=" + this.metricCode + ", quantity=" + this.quantity
			+ ", unit=" + this.unit + ", source=" + this.source + ", subjectId=****]";
	}
}
