package com.lucidx.common.notify;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.lucidx.common.core.config.ProductionSettings;

public final class SmtpTransport implements NotificationTransport {
    private static final Logger log = LoggerFactory.getLogger(SmtpTransport.class);

    private final Session session;

    private final String host;

    private final int port;

    private final String sender;

    private final String username;

    private final String password;

    public SmtpTransport(String host, int port, String sender, String username, String password) {
        if (host == null || !host.matches("[A-Za-z0-9.-]{1,253}") || port < 1 || port > 65535
            || username == null || username.isBlank()) {
            throw new IllegalStateException("需要配置 SMTP 地址、端口和账户");
        }
        Notice.requireMailbox(sender);
        ProductionSettings.secret("NOTIFY_SMTP_PASSWORD", password);
        this.host = host;
        this.port = port;
        this.sender = sender;
        this.username = username;
        this.password = password;

        var settings = new Properties();
        settings.setProperty("mail.smtp.auth", "true");
        settings.setProperty("mail.smtp.starttls.enable", "true");
        settings.setProperty("mail.smtp.starttls.required", "true");
        settings.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        settings.setProperty("mail.smtp.connectiontimeout", "3000");
        settings.setProperty("mail.smtp.timeout", "10000");
        settings.setProperty("mail.smtp.writetimeout", "10000");
        session = Session.getInstance(settings);
    }

    @Override
    public Channel channel() {
        return Channel.SMTP;
    }

    @Override
    public DeliveryResult deliver(Notice notice) {
        if (notice.channel() != channel()) {
            throw new IllegalArgumentException("通知渠道不匹配");
        }
        boolean sending = false;
        boolean accepted = false;
        try (Transport transport = session.getTransport("smtp")) {
            var message = compose(notice);
            transport.connect(host, port, username, password);
            sending = true;
            transport.sendMessage(message, message.getAllRecipients());
            accepted = true;
            return DeliveryResult.ACCEPTED;
        } catch (MessagingException error) {
            log.warn("SMTP_FAILURE deliveryId={} errorType={}", notice.deliveryId(), error.getClass().getSimpleName());
            if (accepted) {
                // QUIT 失败不改变服务器已确认的投递结果。
                return DeliveryResult.ACCEPTED;
            }
            return sending ? DeliveryResult.UNKNOWN : DeliveryResult.RETRYABLE;
        }
    }

    private MimeMessage compose(Notice notice) throws MessagingException {
        String charset = StandardCharsets.UTF_8.name();
        var message = new MimeMessage(session);
        message.setFrom(new InternetAddress(sender, true));
        message.setRecipient(Message.RecipientType.TO, new InternetAddress(notice.address(), true));
        message.setSubject(notice.subject(), charset);
        message.setText(notice.body(), charset);
        message.saveChanges();
        String domain = sender.substring(sender.indexOf('@') + 1);
        message.setHeader("Message-ID", "<" + notice.tenantId() + "." + notice.deliveryId() + "@" + domain + ">");
        return message;
    }
}
