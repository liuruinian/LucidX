package com.lucidx.common.identity;

import java.time.Instant;
import java.util.UUID;

/** 一次性 MFA 挑战，不携带种子、密钥或验证码。 */
public record MfaChallenge(String challengeId, long tenantId, long userId, MfaMethod method,
		Instant expiresAt) {

	public MfaChallenge {
		challengeId = requireUuid(challengeId, "challengeId");
		if (tenantId <= 0 || userId <= 0) {
			throw new IllegalArgumentException("tenantId 和 userId 必须大于 0");
		}
		method = IdentityProviderRef.requireNonNull(method, "method");
		expiresAt = IdentityProviderRef.requireNonNull(expiresAt, "expiresAt");
	}

	static String requireUuid(String value, String field) {
		if (value == null) {
			throw new IllegalArgumentException(field + "不能为空");
		}
		try {
			String normalized = UUID.fromString(value).toString();
			if (!normalized.equalsIgnoreCase(value)) {
				throw new IllegalArgumentException(field + "必须是规范 UUID");
			}
			return normalized;
		}
		catch (IllegalArgumentException invalid) {
			throw new IllegalArgumentException(field + "必须是规范 UUID", invalid);
		}
	}
}
