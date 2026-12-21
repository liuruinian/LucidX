package com.lucidx.system.domain.model.value;

import java.time.OffsetDateTime;

import org.jspecify.annotations.Nullable;

/** 同库只读投影。管理列表、详情和凭证元数据均不读取 Secret 密文。 */
public record ApiKeySummary(Long id, Long tenantId, String tenantCode, String customerCode,
		String customerName, String customerType, String contactPerson, String contactPhone,
		String contactEmail, String region, String appKey, @Nullable Long userId,
		@Nullable String bindUsername, @Nullable String bindNickname, int bindStatus,
		@Nullable OffsetDateTime bindTime, @Nullable OffsetDateTime unbindTime,
		String bindBy, int status, String syncStatus, @Nullable String syncMessage,
		@Nullable OffsetDateTime lastSyncAt, String remark, @Nullable String extJson,
		long authorizedRouteCount, long version, @Nullable OffsetDateTime createdAt,
		@Nullable OffsetDateTime updatedAt) {

	@Override
	public String toString() {
		return "ApiKeySummary[id=" + this.id + "]";
	}

}
