package com.lucidx.system.app.vo;

/** 单批 API-Key 主密钥维护结果；不包含密文、密钥或 Secret。 */
public record ApiKeySecretMaintenanceVO(long scanned, long updated, long deferred, long failed,
		long verified, long invalid, long rolledBack, long nextAfterId) {
}
