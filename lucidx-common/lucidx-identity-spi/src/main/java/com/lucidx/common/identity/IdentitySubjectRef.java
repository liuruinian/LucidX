package com.lucidx.common.identity;

/** 本地用户与外部身份主体的稳定关联。 */
public record IdentitySubjectRef(long tenantId, long userId, String providerId, String externalSubject) {

	public IdentitySubjectRef {
		if (tenantId <= 0 || userId <= 0) {
			throw new IllegalArgumentException("tenantId 和 userId 必须大于 0");
		}
		providerId = IdentityProviderRef.requireProviderId(providerId);
		externalSubject = IdentityProviderRef.requireIdentifier(externalSubject, "externalSubject");
	}

	@Override
	public String toString() {
		return "IdentitySubjectRef[tenantId=" + this.tenantId + ", userId=" + this.userId + ", providerId="
			+ this.providerId + ", externalSubject=****]";
	}
}
