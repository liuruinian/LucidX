package com.lucidx.system.infrastructure.gateway.impl;

import java.util.List;
import java.util.Locale;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.InboxGateway;
import com.lucidx.system.domain.model.entity.InboxMessage;
import com.lucidx.system.domain.model.entity.InboxSearch;
import com.lucidx.system.domain.model.entity.NotificationChannelStatus;
import com.lucidx.system.domain.model.entity.NotificationPreference;
import com.lucidx.system.infrastructure.mapper.InboxMapper;
import com.lucidx.system.infrastructure.mapper.NotificationPreferenceMapper;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "lucidx.notify.enabled", havingValue = "true", matchIfMissing = true)
public class InboxGatewayImpl implements InboxGateway {
	private final InboxMapper mapper;

	private final NotificationPreferenceMapper preferenceMapper;

	public InboxGatewayImpl(InboxMapper mapper, NotificationPreferenceMapper preferenceMapper,
			LxDataScopeInnerInterceptor requiredInterceptor) {
		this.mapper = mapper;
		this.preferenceMapper = preferenceMapper;
	}

	@Override
	public PageResult<InboxMessage> page(long recipient, InboxSearch search) {
		IPage<InboxMessage> result = this.mapper.page(new Page<>(search.pageNum(), search.pageSize()), recipient,
				search, search.orderBy() == null ? null : search.orderBy().trim().toLowerCase(Locale.ROOT),
				search.descending());
		return PageResult.of(result.getRecords(), result.getTotal(), search.pageNum(), search.pageSize());
	}

	@Override
	public long unreadCount(long recipient) {
		return this.mapper.unreadCount(recipient);
	}

	@Override
	public List<String> availableTypes(long recipient) {
		return List.copyOf(this.mapper.availableTypes(recipient));
	}

	@Override
	public int markReadAll(long recipient) {
		List<Long> ids = this.mapper.unreadIds(recipient);
		if (ids.isEmpty()) {
			return 0;
		}
		return this.mapper.markReadBatch(recipient, Long.toString(recipient), ids);
	}

	@Override
	public List<NotificationChannelStatus> channelStatuses(long recipient) {
		return List.copyOf(this.mapper.channelStatuses(recipient));
	}

	@Override
	public List<NotificationPreference> preferences(long recipient) {
		return List.copyOf(this.preferenceMapper.selectAll(recipient));
	}

	@Override
	public void savePreferences(long recipient, List<NotificationPreference> preferences) {
		for (NotificationPreference preference : preferences) {
			this.preferenceMapper.upsert(recipient, preference, Long.toString(recipient));
		}
	}

	@Override
	public void markRead(long id, long recipient) {
		if (this.mapper.markRead(id, recipient, Long.toString(recipient)) != 1) {
			throw new ServiceException(ErrorCode.NOT_FOUND);
		}
	}
}
