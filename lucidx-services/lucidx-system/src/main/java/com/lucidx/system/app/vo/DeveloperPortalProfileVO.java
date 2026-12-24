package com.lucidx.system.app.vo;

import java.time.OffsetDateTime;

/** 开发者门户档案；永不包含 Secret、密文或内部端点。 */
public record DeveloperPortalProfileVO(long tenantId, String tenantCode, String appKey,
		String customerCode, String customerName, long userId, String username, String nickname,
		int status, String syncStatus, OffsetDateTime lastSyncAt) {
}
