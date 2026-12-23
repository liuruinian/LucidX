package com.lucidx.system.app.vo;

import java.util.List;

/** 删除确认仅返回待核对的身份、版本和阻塞原因。 */
public record TenantDeletionVO(Long tenantId, String tenantCode, String tenantName, String revision,
		List<String> blockers) {

	public TenantDeletionVO {
		blockers = List.copyOf(blockers);
	}
}
