package com.lucidx.system.app.vo;

import java.util.List;

/** 当前用户的通知概览。 */
public record InboxSummaryVO(long unreadCount, List<String> availableTypes,
		List<NotificationChannelStatusVO> channelStatuses) {
}
