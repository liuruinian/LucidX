package com.lucidx.system.app.service;

import java.util.List;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.service.support.SaasAccess;
import com.lucidx.system.app.vo.InboxVO;
import com.lucidx.system.domain.gateway.InboxGateway;
import com.lucidx.system.domain.model.entity.InboxMessage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "lucidx.notify.enabled", havingValue = "true", matchIfMissing = true)
public class InboxService {
	private final InboxGateway messages;

	private final SaasAccess access;

	public InboxService(InboxGateway messages, SaasAccess access) {
		this.messages = messages;
		this.access = access;
	}

	@Transactional(readOnly = true)
	public PageResult<InboxVO> page(PageQuery query) {
		long recipient = this.access.require("system:notification:list").userId();
		PageResult<InboxMessage> page = this.messages.page(recipient, query);
		List<InboxVO> rows = page.records().stream()
			.map(InboxVO::from)
			.toList();
		return PageResult.of(rows, page.total(), query);
	}

	@Transactional
	@Audited(operation = "system:notification:read", targetType = "NOTIFICATION")
	public void markRead(long id) {
		long recipient = this.access.require("system:notification:read").userId();
		this.messages.markRead(id, recipient);
	}
}
