package com.lucidx.common.notify;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class NoticeTest {
	private static final UUID DELIVERY = UUID.randomUUID();

	@Test
	void separatesTenantScopedRecipientAndExternalDestinationAndDoesNotLogContent() {
		Notice inbox = Notice.inbox(DELIVERY, 7, 8, "欢迎", "已开通");
		Notice email = new Notice(DELIVERY, 7, 8, Channel.SMTP, "recipient@example.invalid", "欢迎", "已开通");

		assertThat(inbox.channel()).isEqualTo(Channel.IN_APP);
		assertThat(inbox.notificationType()).isEqualTo("SYSTEM");
		assertThat(inbox.recipientId()).isEqualTo(8L);
		assertThat(inbox.tenantId()).isEqualTo(7L);
		assertThat(inbox.deliveryId()).isEqualTo(DELIVERY);
		assertThat(email.toString()).doesNotContain("欢迎", "已开通", "@");
	}

	@Test
	void notificationTypeIsValidatedAndIncludedInIdentity() {
		Notice typed = Notice.inbox(DELIVERY, 7, 8, "安全提醒", "正文", "SECURITY");

		assertThat(typed.notificationType()).isEqualTo("SECURITY");
		assertThat(typed).isNotEqualTo(Notice.inbox(DELIVERY, 7, 8, "安全提醒", "正文", "SYSTEM"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> Notice.inbox(DELIVERY, 7, 8, "标题", "正文", "bad type"));
	}

	@Test
	void smsRequiresOneInternationalNumberAndArchivesRejectUserObjectKeys() {
		Notice sms = new Notice(DELIVERY, 7, 8, Channel.SMS, "+12025550108", "通知", "已开通");
		assertThat(sms.toString()).doesNotContain("202555", "已开通");
		for (String invalid : new String[]{"12025550108", "+0441234", "+1\n02", "+1234567890123456"}) {
			assertThatIllegalArgumentException().isThrownBy(
				() -> new Notice(DELIVERY, 7, 8, Channel.SMS, invalid, "通知", "已开通")
			);
		}
		assertThatIllegalArgumentException().isThrownBy(
			() -> new Notice(DELIVERY, 7, 8, Channel.ARCHIVE, "7/key", "通知", "已开通")
		);
	}

	@Test
	void rejectsHeaderInjectionArbitraryWebhookUrlsAndInvalidRecipients() {
		assertThatIllegalArgumentException().isThrownBy(() -> Notice.inbox(null, 1, 2, "标题", "消息"));
		assertThatIllegalArgumentException().isThrownBy(() -> Notice.inbox(DELIVERY, 0, 2, "标题", "消息"));
		assertThatIllegalArgumentException().isThrownBy(() -> Notice.inbox(DELIVERY, 1, -2, "标题", "消息"));
		assertThatIllegalArgumentException().isThrownBy(() -> Notice.inbox(DELIVERY, 1, 2, "标题\n", "消息"));
		assertThatIllegalArgumentException().isThrownBy(() -> Notice.inbox(DELIVERY, 1, 2, "标题", "x".repeat(4001)));
		for (String invalid : new String[]{"a@example.invalid\r\nBcc:b@example.invalid",
				"a@x.invalid,b@y.invalid", "no-email"}) {
			assertThatIllegalArgumentException().isThrownBy(
				() -> new Notice(DELIVERY, 1, 2, Channel.SMTP, invalid, "标题", "消息")
			);
		}
		assertThatIllegalArgumentException().isThrownBy(
			() -> new Notice(DELIVERY, 1, 2, Channel.WEBHOOK, "https://example.invalid", "标题", "消息")
		);
	}
}
