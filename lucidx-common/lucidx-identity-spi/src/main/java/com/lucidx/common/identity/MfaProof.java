package com.lucidx.common.identity;

/** 租户和用户作用域内的一次性 MFA 证明；字符串表示必须始终脱敏。 */
public record MfaProof(long tenantId, long userId, String challengeId, String proof) {

	public MfaProof {
		if (tenantId <= 0 || userId <= 0) {
			throw new IllegalArgumentException("tenantId 和 userId 必须大于 0");
		}
		challengeId = MfaChallenge.requireUuid(challengeId, "challengeId");
		proof = IdentityProviderRef.requireText(proof, "proof", 4096);
	}

	@Override
	public String toString() {
		return "MfaProof[tenantId=" + this.tenantId + ", userId=" + this.userId + ", challengeId="
			+ this.challengeId + ", proof=****]";
	}
}
