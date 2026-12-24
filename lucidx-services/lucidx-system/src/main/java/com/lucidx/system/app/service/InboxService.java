package com.lucidx.system.app.service;

import java.util.List;
import java.util.Set;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.InboxPageQuery;
import com.lucidx.system.app.dto.NotificationPreferenceCmd;
import com.lucidx.system.app.service.support.SaasAccess;
import com.lucidx.system.app.vo.InboxSummaryVO;
import com.lucidx.system.app.vo.InboxVO;
import com.lucidx.system.app.vo.NotificationChannelStatusVO;
import com.lucidx.system.app.vo.NotificationPreferenceVO;
import com.lucidx.system.domain.gateway.InboxGateway;
import com.lucidx.system.domain.model.entity.InboxMessage;
import com.lucidx.system.domain.model.entity.InboxSearch;
import com.lucidx.system.domain.model.entity.NotificationPreference;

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
		InboxPageQuery converted = new InboxPageQuery();
		converted.setPageNum(query.getPageNum());
		converted.setPageSize(query.getPageSize());
		converted.setOrderBy(query.getOrderBy());
		converted.setOrderDirection(query.getOrderDirection());
		return page(converted);
	}

	@Transactional(readOnly = true)
	public PageResult<InboxVO> page(InboxPageQuery query) {
		long recipient = this.access.require("system:notification:list").userId();
		InboxSearch search = new InboxSearch(trimToNull(query.getKeyword()),
			trimToNull(query.getNotificationType()), query.getReadStatus().toUpperCase(),
			query.getPageNum(), query.getPageSize(), query.getOrderBy(),
			"DESC".equalsIgnoreCase(query.getOrderDirection()));
		PageResult<InboxMessage> page = this.messages.page(recipient, search);
		List<InboxVO> rows = page.records().stream()
			.map(InboxVO::from)
			.toList();
		return PageResult.of(rows, page.total(), query);
	}

	@Transactional(readOnly = true)
	public InboxSummaryVO summary() {
		long recipient = this.access.require("system:notification:list").userId();
		List<NotificationChannelStatusVO> statuses = this.messages.channelStatuses(recipient).stream()
			.map(status -> new NotificationChannelStatusVO(status.channel(), status.ready(), status.sending(),
				status.delivered(), status.dead(), status.lastDeliveredAt()))
			.toList();
		return new InboxSummaryVO(this.messages.unreadCount(recipient),
			this.messages.availableTypes(recipient), statuses);
	}

	@Transactional
	@Audited(operation = "system:notification:read", targetType = "NOTIFICATION")
	public void markRead(long id) {
		long recipient = this.access.require("system:notification:read").userId();
		this.messages.markRead(id, recipient);
	}

	@Transactional
	@Audited(operation = "system:notification:read-all", targetType = "NOTIFICATION", targetIndex = -1)
	public int markReadAll() {
		long recipient = this.access.require("system:notification:read").userId();
		return this.messages.markReadAll(recipient);
	}

	@Transactional(readOnly = true)
	public List<NotificationPreferenceVO> preferences() {
		long recipient = this.access.require("system:notification:read").userId();
		return this.messages.preferences(recipient).stream()
			.map(preference -> new NotificationPreferenceVO(preference.channel(),
				preference.notificationType(), preference.enabled()))
			.toList();
	}

	@Transactional
	@Audited(operation = "system:notification:preference", targetType = "NOTIFICATION", targetIndex = -1)
	public void savePreferences(List<NotificationPreferenceCmd> commands) {
		long recipient = this.access.require("system:notification:read").userId();
		if (commands == null || commands.size() > 100) {
			throw ServiceException.paramInvalid("通知偏好数量必须为 1 至 100 条");
		}
		Set<String> unique = new java.util.HashSet<>();
		List<NotificationPreference> preferences = new java.util.ArrayList<>();
		for (NotificationPreferenceCmd command : commands) {
			if (command == null || !Set.of("IN_APP", "SMTP", "WEBHOOK").contains(command.channel())
					|| !command.notificationType().matches("[A-Z][A-Z0-9_]{0,31}")) {
				throw ServiceException.paramInvalid("通知偏好无效");
			}
			String key = command.channel() + ":" + command.notificationType();
			if (!unique.add(key)) {
				throw ServiceException.paramInvalid("通知偏好存在重复项");
			}
			preferences.add(new NotificationPreference(command.channel(), command.notificationType(),
				command.enabled()));
		}
		this.messages.savePreferences(recipient, List.copyOf(preferences));
	}

	private static String trimToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}
}
