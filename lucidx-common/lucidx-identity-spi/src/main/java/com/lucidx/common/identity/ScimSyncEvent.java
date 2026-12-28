package com.lucidx.common.identity;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** SCIM 同步已完成；只记录定位信息、结果和稳定原因码。 */
public record ScimSyncEvent(String eventId, long tenantId, String providerId, String externalId,
		ScimOperation operation, boolean succeeded, @Nullable String reasonCode, Instant occurredAt) {

	public ScimSyncEvent {
		eventId = MfaChallenge.requireUuid(eventId, "eventId");
		if (tenantId <= 0) {
			throw new IllegalArgumentException("tenantId 必须大于 0");
		}
		providerId = IdentityProviderRef.requireProviderId(providerId);
		externalId = IdentityProviderRef.requireIdentifier(externalId, "externalId");
		operation = IdentityProviderRef.requireNonNull(operation, "operation");
		if (succeeded) {
			if (reasonCode != null) {
				throw new IllegalArgumentException("成功事件不能携带 reasonCode");
			}
		}
		else {
			reasonCode = ScimResult.requireReasonCode(reasonCode);
		}
		occurredAt = IdentityProviderRef.requireNonNull(occurredAt, "occurredAt");
	}
}
