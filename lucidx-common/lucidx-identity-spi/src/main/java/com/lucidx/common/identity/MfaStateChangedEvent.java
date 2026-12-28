package com.lucidx.common.identity;

import java.time.Instant;

/** 用户 MFA 状态已变化；事件不包含种子、证明或恢复码。 */
public record MfaStateChangedEvent(String eventId, long tenantId, long userId, MfaMethod method,
		boolean enrolled, Instant occurredAt) {

	public MfaStateChangedEvent {
		eventId = MfaChallenge.requireUuid(eventId, "eventId");
		if (tenantId <= 0 || userId <= 0) {
			throw new IllegalArgumentException("tenantId 和 userId 必须大于 0");
		}
		method = IdentityProviderRef.requireNonNull(method, "method");
		occurredAt = IdentityProviderRef.requireNonNull(occurredAt, "occurredAt");
	}
}
