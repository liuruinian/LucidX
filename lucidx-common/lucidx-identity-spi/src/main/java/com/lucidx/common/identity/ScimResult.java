package com.lucidx.common.identity;

import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/** SCIM 同步结果；失败原因使用稳定枚举码，不返回外部原始响应。 */
public record ScimResult(long tenantId, String providerId, String externalId, ScimOperation operation,
		@Nullable Long userId, boolean applied, @Nullable String reasonCode) {

	private static final Pattern REASON_CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");

	public ScimResult {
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
		if (applied && userId == null) {
			throw new IllegalArgumentException("成功结果必须指定 userId");
		}
		if (applied) {
			if (reasonCode != null) {
				throw new IllegalArgumentException("成功结果不能携带 reasonCode");
			}
		}
		else {
			reasonCode = requireReasonCode(reasonCode);
		}
	}

	static String requireReasonCode(@Nullable String value) {
		if (value == null || !REASON_CODE.matcher(value).matches()) {
			throw new IllegalArgumentException("失败结果必须携带合法 reasonCode");
		}
		return value;
	}
}
