package com.lucidx.common.identity;

import org.jspecify.annotations.Nullable;

/** SCIM 同步命令；只携带定位本地用户所需的最小标识。 */
public record ScimCommand(long tenantId, String providerId, String externalId, ScimOperation operation,
		@Nullable Long userId) {

	public ScimCommand {
		if (tenantId <= 0) {
			throw new IllegalArgumentException("tenantId 必须大于 0");
		}
		providerId = IdentityProviderRef.requireProviderId(providerId);
		externalId = IdentityProviderRef.requireIdentifier(externalId, "externalId");
		operation = IdentityProviderRef.requireNonNull(operation, "operation");
		if (userId != null && userId <= 0) {
			throw new IllegalArgumentException("userId 必须大于 0");
		}
		if (operation != ScimOperation.CREATE && userId == null) {
			throw new IllegalArgumentException(operation + " 必须指定 userId");
		}
	}
}
