package com.lucidx.common.core.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Enumeration;

import org.jspecify.annotations.Nullable;

/**
 * 内部凭据头只接受一个完整值。容器或代理合并的多值也必须拒绝。
 *
 * @since 0.1.0
 */
public final class InternalCredential {
	private InternalCredential() {
	}

	public static boolean matches(@Nullable String expected, @Nullable Enumeration<String> headers) {
		if (headers == null || !headers.hasMoreElements()) {
			return false;
		}
		String supplied = headers.nextElement();
		return !headers.hasMoreElements() && matchesValue(expected, supplied);
	}

	/** 校验框架已解析的单值头，并拒绝以逗号合并的多值。 */
	public static boolean matchesValue(@Nullable String expected, @Nullable String supplied) {
		if (expected == null || expected.isBlank() || supplied == null
				|| supplied.isBlank() || supplied.contains(",")) {
			return false;
		}
		return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
			supplied.getBytes(StandardCharsets.UTF_8));
	}
}
