package com.lucidx.system.infrastructure.gateway.impl;

import java.util.Locale;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.InboxGateway;
import com.lucidx.system.domain.model.entity.InboxMessage;
import com.lucidx.system.infrastructure.mapper.InboxMapper;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "lucidx.notify.enabled", havingValue = "true", matchIfMissing = true)
public class InboxGatewayImpl implements InboxGateway {
	private final InboxMapper mapper;

	public InboxGatewayImpl(InboxMapper mapper, LxDataScopeInnerInterceptor requiredInterceptor) {
		this.mapper = mapper;
	}

	@Override
	public PageResult<InboxMessage> page(long recipient, PageQuery query) {
		IPage<InboxMessage> result = this.mapper.page(new Page<>(query.getPageNum(), query.getPageSize()), recipient,
				query.getOrderBy() == null ? null : query.getOrderBy().trim().toLowerCase(Locale.ROOT),
				"DESC".equalsIgnoreCase(query.getOrderDirection()));
		return PageResult.of(result.getRecords(), result.getTotal(), query);
	}

	@Override
	public void markRead(long id, long recipient) {
		if (this.mapper.markRead(id, recipient, Long.toString(recipient)) != 1) {
			throw new ServiceException(ErrorCode.NOT_FOUND);
		}
	}
}
