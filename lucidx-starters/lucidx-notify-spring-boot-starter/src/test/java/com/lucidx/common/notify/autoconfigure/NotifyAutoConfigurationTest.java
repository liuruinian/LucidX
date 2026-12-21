package com.lucidx.common.notify.autoconfigure;

import java.util.UUID;

import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.common.notify.NotificationTransport;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class NotifyAutoConfigurationTest {
	private final ApplicationContextRunner base = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(NotifyAutoConfiguration.class));

	private final ApplicationContextRunner jdbc = this.base
		.withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
		.withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class));

	@Test
	void assemblesOnlyTheDatabaseChannelByDefault() {
		this.jdbc.run(context -> {
			assertThat(context).hasSingleBean(NoticePublisher.class);
			assertThat(context).hasSingleBean(NotificationDispatcher.class);
			assertThat(context).doesNotHaveBean(NotificationTransport.class);
		});
	}

	@Test
	void skipsApplicationsWithoutDatabaseOrWhenDisabled() {
		this.base.run(context -> assertThat(context).doesNotHaveBean(NoticePublisher.class));
		this.jdbc.withPropertyValues("lucidx.notify.enabled=false").run(context -> {
			assertThat(context).doesNotHaveBean(NoticePublisher.class);
			assertThat(context).doesNotHaveBean(NotificationDispatcher.class);
		});
	}

	@Test
	void replacesBothSidesIndependently() {
		NoticePublisher custom = mock(NoticePublisher.class);
		this.jdbc.withBean(NoticePublisher.class, () -> custom)
			.run(context -> assertThat(context.getBean(NoticePublisher.class)).isSameAs(custom));

		NotificationDispatcher dispatcher = mock(NotificationDispatcher.class);
		this.jdbc.withBean(NotificationDispatcher.class, () -> dispatcher)
			.run(context -> assertThat(context.getBean(NotificationDispatcher.class)).isSameAs(dispatcher));
	}

	@Test
	void requiresTlsAndExplicitOutboundCredentials() {
		this.jdbc.withPropertyValues("lucidx.notify.smtp.enabled=true")
			.run(context -> assertThat(context).hasFailed());
		this.jdbc.withPropertyValues(
			"lucidx.notify.webhook.enabled=true",
			"lucidx.notify.webhook.endpoint=http://example.invalid",
			"lucidx.notify.webhook.token=" + UUID.randomUUID()
		).run(context -> assertThat(context).hasFailed());
		this.jdbc.withPropertyValues(
			"lucidx.notify.smtp.enabled=true",
			"lucidx.notify.smtp.host=smtp.example.invalid",
			"lucidx.notify.smtp.sender=sender@example.invalid",
			"lucidx.notify.smtp.username=" + UUID.randomUUID(),
			"lucidx.notify.smtp.password=" + UUID.randomUUID(),
			"lucidx.notify.webhook.enabled=true",
			"lucidx.notify.webhook.endpoint=https://example.invalid/notifications",
			"lucidx.notify.webhook.token=" + UUID.randomUUID()
		).run(context -> assertThat(context.getBeansOfType(NotificationTransport.class)).hasSize(2));
	}

	@Test
	void bindRejectsUnboundedAttemptsAndProtectsChannelCredentials() {
		this.jdbc.withPropertyValues("lucidx.notify.max-attempts=11")
			.run(context -> assertThat(context).hasFailed());
		String secret = UUID.randomUUID().toString();
		this.jdbc.withPropertyValues(
			"lucidx.notify.smtp.enabled=true",
			"lucidx.notify.smtp.host=smtp.example.invalid",
			"lucidx.notify.smtp.sender=sender@example.invalid",
			"lucidx.notify.smtp.username=" + secret,
			"lucidx.notify.smtp.password=" + secret,
			"lucidx.notify.webhook.enabled=true",
			"lucidx.notify.webhook.endpoint=https://example.invalid/notify",
			"lucidx.notify.webhook.token=" + secret
		).run(context -> {
			assertThat(context.getBean(NotifyProperties.Smtp.class).toString()).doesNotContain(secret);
			assertThat(context.getBean(NotifyProperties.Webhook.class).toString()).doesNotContain(secret);
		});
	}
}
