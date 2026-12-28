package com.lucidx.common.identity;

/** MFA 挑战与验证端口；实现必须处理一次性、过期、限流和审计。 */
public interface MfaService {

	MfaChallenge challenge(long tenantId, long userId, MfaMethod method);

	boolean verify(MfaProof proof);
}
