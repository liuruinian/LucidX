package com.lucidx.system.app.vo;

import java.util.List;

import com.lucidx.common.dto.PageResult;

/** 仅报告本服务实例是否支持企业开通。具体操作仍需权限和租户上下文校验。 */
public record TenantPageVO(List<TenantVO> records, long total, int pageNum, int pageSize,
		boolean provisioningEnabled) {

	public TenantPageVO {
		records = List.copyOf(records);
	}

	public static TenantPageVO from(PageResult<TenantVO> page, boolean enabled) {
		return new TenantPageVO(page.records(), page.total(), page.pageNum(), page.pageSize(), enabled);
	}
}
