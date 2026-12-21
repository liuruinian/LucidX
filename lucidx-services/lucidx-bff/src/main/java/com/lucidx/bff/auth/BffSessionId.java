package com.lucidx.bff.auth;

import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/** 首次发放 256 位随机 ID。轮换后保留不可逆分片标识和独立的 256 位新随机量。 */
final class BffSessionId {
	private static final Pattern FORMAT = Pattern.compile("(?:[a-f0-9]{64}[.])?[A-Za-z0-9_-]{43}");

	private BffSessionId() {
	}

	static boolean valid(@Nullable String sessionId) {
		return sessionId != null && FORMAT.matcher(sessionId).matches();
	}

	static String rotate(String sessionId) {
		return family(sessionId) + "." + BffTokens.randomToken();
	}

	static String key(String sessionId) {
		return "lucidx:bff:session:v2:{" + family(sessionId) + "}";
	}

	private static String family(String sessionId) {
		if (!valid(sessionId)) {
			throw new IllegalArgumentException("会话编号不合法");
		}
		int separator = sessionId.indexOf('.');
		return separator < 0 ? BffTokens.sha256(sessionId) : sessionId.substring(0, separator);
	}
}
