package com.lucidx.system.domain.model.entity;

/** 站内信查询条件；排序字段仍由 Mapper 白名单解析。 */
public record InboxSearch(String keyword, String notificationType, String readStatus,
		int pageNum, int pageSize, String orderBy, boolean descending) {
	public InboxSearch {
		if (pageNum < 1 || pageSize < 1 || pageSize > 200) {
			throw new IllegalArgumentException("站内信分页无效");
		}
		if (notificationType != null && !notificationType.isBlank()
				&& !notificationType.matches("[A-Z][A-Z0-9_]{0,31}")) {
			throw new IllegalArgumentException("通知类型无效");
		}
		if (readStatus == null || !java.util.Set.of("ALL", "READ", "UNREAD").contains(readStatus)) {
			throw new IllegalArgumentException("已读状态无效");
		}
	}
}
