package com.lucidx.common.notify.autoconfigure;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import com.lucidx.common.notify.JdbcNoticePublisher;
import com.lucidx.common.notify.JdbcNotificationDispatcher;
import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.common.notify.NotificationTransport;
import com.lucidx.common.notify.SmtpTransport;
import com.lucidx.common.notify.WebhookTransport;

@AutoConfiguration(afterName = {
    "org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration",
    "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration"
})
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
        @Value("${lucidx.notify.max-attempts:5}") int attempts
    ) {
        return new JdbcNotificationDispatcher(sql, transactions, transports, attempts);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "jakarta.mail.Session")
    @ConditionalOnProperty(name = "lucidx.notify.smtp.enabled", havingValue = "true")
    static class SmtpConfiguration {
        @Bean
        @ConditionalOnMissingBean
        SmtpTransport smtpTransport(
            @Value("${lucidx.notify.smtp.host:}") String host,
            @Value("${lucidx.notify.smtp.port:587}") int port,
            @Value("${lucidx.notify.smtp.sender:}") String sender,
            @Value("${lucidx.notify.smtp.username:}") String username,
            @Value("${lucidx.notify.smtp.password:}") String password
        ) {
            return new SmtpTransport(host, port, sender, username, password);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "com.fasterxml.jackson.databind.ObjectMapper")
    @ConditionalOnProperty(name = "lucidx.notify.webhook.enabled", havingValue = "true")
    static class WebhookConfiguration {
        @Bean
        @ConditionalOnMissingBean
        WebhookTransport webhookTransport(
            @Value("${lucidx.notify.webhook.endpoint:}") String endpoint,
            @Value("${lucidx.notify.webhook.token:}") String token
        ) {
            return new WebhookTransport(endpoint, token);
        }
    }
}
