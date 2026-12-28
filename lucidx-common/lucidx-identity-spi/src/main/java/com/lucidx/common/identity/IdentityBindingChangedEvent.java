package com.lucidx.common.identity;

import java.time.Instant;

/** 本地用户与外部身份主体的绑定关系已变化。 */
public record IdentityBindingChangedEvent(String eventId, long tenantId, long userId, String providerId,
		String externalSubject, Instant occurredAt) {

	public IdentityBindingChangedEvent {
		eventId = MfaChallenge.requireUuid(eventId, "eventId");
		if (tenantId <= 0 || userId <= 0) {
			throw new IllegalArgumentException("tenantId 和 userId 必须大于 0");
		}
		providerId = IdentityProviderRef.requireProviderId(providerId);
		externalSubject = IdentityProviderRef.requireIdentifier(externalSubject, "externalSubject");
		occurredAt = IdentityProviderRef.requireNonNull(occurredAt, "occurredAt");
	}

	@Override
	public String toString() {
		return "IdentityBindingChangedEvent[eventId=" + this.eventId + ", tenantId=" + this.tenantId
			+ ", userId=" + this.userId + ", providerId=" + this.providerId + ", externalSubject=****"
			+ ", occurredAt=" + this.occurredAt + "]";
	}
}
