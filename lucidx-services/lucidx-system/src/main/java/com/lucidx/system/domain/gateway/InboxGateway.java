package com.lucidx.system.domain.gateway;

import java.util.List;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.InboxMessage;
import com.lucidx.system.domain.model.entity.InboxSearch;
import com.lucidx.system.domain.model.entity.NotificationChannelStatus;
import com.lucidx.system.domain.model.entity.NotificationPreference;

public interface InboxGateway {
	PageResult<InboxMessage> page(long recipient, InboxSearch search);

	long unreadCount(long recipient);

	List<String> availableTypes(long recipient);

	int markReadAll(long recipient);

	List<NotificationChannelStatus> channelStatuses(long recipient);

	List<NotificationPreference> preferences(long recipient);

	void savePreferences(long recipient, List<NotificationPreference> preferences);

	void markRead(long id, long recipient);
}
