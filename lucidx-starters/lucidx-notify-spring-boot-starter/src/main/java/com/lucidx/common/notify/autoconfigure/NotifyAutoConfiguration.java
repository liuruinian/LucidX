package com.lucidx.common.notify.autoconfigure;

import java.util.List;

import com.lucidx.common.notify.JdbcNoticePublisher;
import com.lucidx.common.notify.JdbcNotificationDispatcher;
import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.common.notify.NotificationTransport;
import com.lucidx.common.notify.SmtpTransport;
import com.lucidx.common.notify.WebhookTransport;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

@AutoConfiguration(afterName = {
	"org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration",
	"org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration"
})
@EnableConfigurationProperties(NotifyProperties.class)
@ConditionalOnClass({JdbcTemplate.class, PlatformTransactionManager.class})
@ConditionalOnBean({JdbcTemplate.class, PlatformTransactionManager.class})
@ConditionalOnProperty(prefix = "lucidx.notify", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NotifyAutoConfiguration {
	@Bean
	@ConditionalOnMissingBean
	NoticePublisher noticePublisher(JdbcTemplate sql, PlatformTransactionManager transactions) {
		return new JdbcNoticePublisher(sql, transactions);
	}

	@Bean
	@ConditionalOnMissingBean
	NotificationDispatcher notificationDispatcher(
		JdbcTemplate sql,
		PlatformTransactionManager transactions,
		List<NotificationTransport> transports,
		NotifyProperties properties
	) {
		return new JdbcNotificationDispatcher(sql, transactions, transports, properties.maxAttempts());
	}

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnClass(name = "jakarta.mail.Session")
	@ConditionalOnProperty(name = "lucidx.notify.smtp.enabled", havingValue = "true")
	@EnableConfigurationProperties(NotifyProperties.Smtp.class)
	static class SmtpConfiguration {
		@Bean
		@ConditionalOnMissingBean
		SmtpTransport smtpTransport(NotifyProperties.Smtp settings) {
			return new SmtpTransport(settings.host(), settings.port(), settings.sender(),
				settings.username(), settings.password());
		}
	}

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnClass(name = "tools.jackson.databind.ObjectMapper")
	@ConditionalOnProperty(name = "lucidx.notify.webhook.enabled", havingValue = "true")
	@EnableConfigurationProperties(NotifyProperties.Webhook.class)
	static class WebhookConfiguration {
		@Bean
		@ConditionalOnMissingBean
		WebhookTransport webhookTransport(NotifyProperties.Webhook settings) {
			return new WebhookTransport(settings.endpoint(), settings.token());
		}
	}
}
