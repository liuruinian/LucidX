package com.lucidx.bff.auth;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.util.StringUtils;

/** 权限和角色来自 PostgreSQL text，不能包含 NUL。分隔符可保留逗号和其他 Unicode 内容。 */
final class BffSessionHash {
	private static final String SEPARATOR = "\0";

	private BffSessionHash() {
	}

	static List<String> fields(BffSession session) {
		List<String> fields = new ArrayList<>();
		fields.addAll(List.of(
			"id", session.getSessionId(),
			"user", session.getUserId(),
			"username", session.getUsername(),
			"tenant", session.getTenantId(),
			"code", session.getTenantCode(),
			"isolation", session.getIsolation(),
			"permissions", encode(session.getPermissions()),
			"roles", encode(session.getRoles()),
			"version", Long.toString(session.getSessionVersion()),
			"access", session.getAccessToken(),
			"refresh", Objects.toString(session.getRefreshToken(), ""),
			"accessAt", epoch(session.getAccessExpiresAt()),
			"refreshAt", epoch(session.getRefreshExpiresAt()),
			"created", epoch(session.getCreatedAt()),
			"last", epoch(session.getLastSeenAt()),
			"absolute", epoch(session.getAbsoluteExpiresAt()),
			"csrf", session.getCsrfToken()
		));
		return fields;
	}

	/** 顺序对应 session-read.lua。每个视图严格检查列数，缺失值不得错位读取。 */
	static BffSession read(List<?> values, Projection projection) {
		if (values.size() != projection.columns) {
			throw new IllegalStateException("会话响应长度异常");
		}
		BffSession session = new BffSession();
		session.setUserId(required(values, 0));
		session.setUsername(required(values, 1));
		session.setTenantId(required(values, 2));
		session.setTenantCode(required(values, 3));
		session.setIsolation(required(values, 4));
		session.setPermissions(decode(text(values, 5)));
		session.setRoles(decode(text(values, 6)));
		session.setSessionVersion(Long.parseLong(required(values, 7)));
		session.setCsrfToken(required(values, 8));
		session.setSessionId(required(values, 9));
		session.setLastSeenAt(instant(values, 10));
		session.setAbsoluteExpiresAt(instant(values, 11));
		session.setRenewed("1".equals(required(values, 12)));
		if (projection != Projection.PROFILE) {
			session.setAccessToken(required(values, 13));
			session.setAccessExpiresAt(instant(values, 14));
		}
		if (projection == Projection.FULL) {
			String refresh = text(values, 15);
			session.setRefreshToken(StringUtils.hasText(refresh) ? refresh : null);
			session.setRefreshExpiresAt(instant(values, 16));
			session.setCreatedAt(instant(values, 17));
		}
		return session;
	}

	private static String text(List<?> values, int index) {
		if (values.get(index) instanceof String value) {
			return value;
		}
		throw new IllegalStateException("会话字段类型异常");
	}

	private static String required(List<?> values, int index) {
		String value = text(values, index);
		if (value.isBlank()) {
			throw new IllegalStateException("会话缺少字段");
		}
		return value;
	}

	private static String encode(List<String> values) {
		if (values == null || values.isEmpty()) {
			return "";
		}
		for (String value : values) {
			if (value.isBlank() || value.contains(SEPARATOR)) {
				throw new IllegalArgumentException("角色或权限格式无效");
			}
		}
		return String.join(SEPARATOR, values);
	}

	private static List<String> decode(String value) {
		return value.isEmpty() ? List.of() : List.of(value.split(SEPARATOR, -1));
	}

	private static String epoch(Instant time) {
		return Long.toString(time.toEpochMilli());
	}

	private static Instant instant(List<?> values, int index) {
		return Instant.ofEpochMilli(Long.parseLong(required(values, index)));
	}

	enum Projection {
		PROFILE(13),
		BEARER(15),
		PROXY(15),
		FULL(18);

		private final int columns;

		Projection(int columns) {
			this.columns = columns;
		}
	}
}
