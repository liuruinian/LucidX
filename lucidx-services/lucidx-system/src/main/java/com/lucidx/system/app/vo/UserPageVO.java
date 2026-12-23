package com.lucidx.system.app.vo;

import java.util.List;

import org.jspecify.annotations.Nullable;

/** 账号占用量按租户计算，不随筛选和翻页变化。全租户总览不返回单租户额度。 */
public record UserPageVO(List<UserVO> records, long total, int pageNum, int pageSize,
		boolean readOnly, @Nullable Long usedAccounts, @Nullable Integer maxUsers) {

	public UserPageVO {
		records = List.copyOf(records);
	}
}
