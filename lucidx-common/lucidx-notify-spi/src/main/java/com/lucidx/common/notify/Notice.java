package com.lucidx.common.notify;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * deliveryId 标识同一租户内的一次逻辑投递。外部 Webhook 只使用受控配置中的固定地址。
 */
public record Notice(
	UUID deliveryId,
	long tenantId,
	long recipientId,
	Channel channel,
	String address,
	String subject,
	String body,
	String notificationType
) {
	private static final Pattern MAILBOX = Pattern.compile(
		"[a-zA-Z0-9._%+-]{1,64}@[a-zA-Z0-9-]{1,63}(?:\\.[a-zA-Z0-9-]{1,63})+"
	);

	public Notice {
		if (deliveryId == null || tenantId <= 0 || recipientId <= 0 || channel == null) {
			throw new IllegalArgumentException("缺少通知身份或投递渠道");
		}
		if (subject == null || subject.isBlank() || subject.length() > 160 || subject.chars()
				.anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("通知主题无效");
		}
		if (body == null || body.isBlank() || body.length() > 4_000 || body.indexOf('\0') >= 0) {
			throw new IllegalArgumentException("通知正文无效");
		}
		if (notificationType == null || !notificationType.matches("[A-Z][A-Z0-9_]{0,31}")) {
			throw new IllegalArgumentException("通知类型无效");
		}
		if (channel == Channel.SMTP) {
			requireMailbox(address);
		}
		else if (channel == Channel.SMS) {
			if (address == null || !address.matches("[+][1-9][0-9]{6,14}") || body.length() > 320) {
				throw new IllegalArgumentException("短信需要单个国际格式号码且不超过 320 字");
			}
		}
		else if (address != null) {
			throw new IllegalArgumentException("此渠道不接受外部地址");
		}
	}

	public Notice(UUID deliveryId, long tenantId, long recipientId, Channel channel,
			String address, String subject, String body) {
		this(deliveryId, tenantId, recipientId, channel, address, subject, body, "SYSTEM");
	}

	public static Notice inbox(UUID deliveryId, long tenantId, long recipientId, String subject, String body) {
		return inbox(deliveryId, tenantId, recipientId, subject, body, "SYSTEM");
	}

	public static Notice inbox(UUID deliveryId, long tenantId, long recipientId,
			String subject, String body, String notificationType) {
		return new Notice(deliveryId, tenantId, recipientId, Channel.IN_APP, null,
			subject, body, notificationType);
	}

	public static void requireMailbox(String address) {
		if (address == null || address.length() > 254 || !MAILBOX.matcher(address).matches()) {
			throw new IllegalArgumentException("只允许单个邮箱地址");
		}
	}

	@Override
	public String toString() {
		return "Notice[deliveryId=" + this.deliveryId + ", channel=" + this.channel + "]";
	}
}
