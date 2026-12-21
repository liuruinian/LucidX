package com.lucidx.integration.app;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.notify.Channel;
import com.lucidx.common.notify.Notice;
import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.notify.NotificationTransport;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.extension.ExtensionAccess;
import com.lucidx.integration.domain.IntegrationGrants;
import com.lucidx.integration.domain.IntegrationGrants.Binding;
import com.lucidx.integration.domain.IntegrationGrants.Grant;

import org.springframework.transaction.annotation.Transactional;

@Transactional
public class IntegrationService {
	private final ExtensionAccess access;

	private final IntegrationGrants grants;

	private final NoticePublisher notices;

	private final List<Channel> channels;

	public IntegrationService(
		ExtensionAccess access,
		IntegrationGrants grants,
		NoticePublisher notices,
		List<NotificationTransport> transports
	) {
		this.access = access;
		this.grants = grants;
		this.notices = notices;
		EnumSet<Channel> available = EnumSet.of(Channel.IN_APP);
		for (NotificationTransport transport : transports) {
			available.add(transport.channel());
		}
		this.channels = List.copyOf(available);
	}

	@Audited(operation = "system:integration:list", targetType = "INTEGRATION", targetIndex = -1)
	public Catalog list() {
		this.access.require("system:integration:list");
		this.access.require("system:apikey:list");
		List<IntegrationService.Summary> entries = this.grants.list().stream()
			.map(grant -> new Summary(grant.id(), grant.keyId(), grant.label(), grant.channel()))
			.toList();
		return new Catalog(entries, this.channels);
	}

	@Audited(operation = "system:integration:connect", targetType = "INTEGRATION", fromResult = true)
	public long connect(Connect command) {
		DataScopePolicy actor = this.access.creator("system:integration:connect");
		this.access.require("system:apikey:list");
		this.access.require("system:apikey:authorize");
		if (!this.channels.contains(command.channel()) || !command.label()
				.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} _.-]{0,47}")) {
			throw ServiceException.paramInvalid("渠道未启用或接入标签不合法");
		}

		IntegrationGrants.Binding binding = this.grants.available(actor.tenantId(), command.keyId())
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "没有可用的已绑定且已同步的企业 API-Key"));
		Notice receipt = receipt(actor.tenantId(), binding, command.channel());
		IntegrationGrants.Grant grant = new Grant(
			IdGenerator.nextId(),
			command.keyId(),
			binding.userId(),
			binding.version(),
			command.label(),
			command.channel(),
			receipt.deliveryId().toString()
		);
		this.grants.issue(grant, actor.userId());
		this.notices.enqueue(receipt);
		return grant.id();
	}

	@Audited(operation = "system:integration:revoke", targetType = "INTEGRATION")
	public void revoke(long id) {
		this.access.require("system:integration:revoke");
		this.access.require("system:apikey:authorize");
		if (!this.grants.revoke(id)) {
			throw new ServiceException(ErrorCode.NOT_FOUND);
		}
	}

	@Transactional(readOnly = true)
	public Optional<Identity> identify(String consumer) {
		return this.grants.resolve(consumer)
			.map(key -> new Identity(key.tenantId(), key.tenantCode(), key.sessionVersion(), key.grantId(),
				key.label()));
	}

	@Audited(operation = "open:integration:status", targetType = "INTEGRATION", fromResult = true)
	public Status status(Identity identity) {
		return new Status(identity.grantId(), identity.label(), "ACTIVE");
	}

	private Notice receipt(long tenant, Binding binding, Channel channel) {
		String destination = switch (channel) {
			case SMS -> binding.mobile();
			case SMTP -> binding.email();
			default -> null;
		};
		try {
			return new Notice(
				UUID.randomUUID(),
				tenant,
				binding.userId(),
				channel,
				destination,
				"接入状态授权",
				"已开启 API-Key 连接状态查询。如非授权操作，请联系企业管理员。"
			);
		}
		catch (IllegalArgumentException invalid) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "绑定账号缺少有效的渠道收件地址", invalid);
		}
	}

	public record Connect(
		@NotNull @Positive Long keyId,
		@NotBlank @Size(max = 48) String label,
		@NotNull Channel channel
	) {
	}

	public record Catalog(
		List<Summary> grants,
		List<Channel> channels
	) {
	}

	public record Summary(
		long id,
		long keyId,
		String label,
		Channel channel
	) {
	}

	public record Identity(
		long tenantId,
		String tenantCode,
		long version,
		long grantId,
		String label
	) {
	}

	public record Status(
		long id,
		String label,
		String state
	) {
	}
}
