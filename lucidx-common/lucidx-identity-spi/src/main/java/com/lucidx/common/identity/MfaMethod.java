package com.lucidx.common.identity;

/** MFA 验证方式；恢复码必须由适配器单独限定次数和有效期。 */
public enum MfaMethod {
	TOTP,
	WEBAUTHN,
	RECOVERY_CODE
}
