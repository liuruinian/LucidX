package com.lucidx.common.notify;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.lucidx.common.core.config.ProductionSettings;

/**
 * 单一受控目的地址。透传投递编号供接收方防重，不自动跳转，不将服务端响应写入日志。
 */
public final class WebhookTransport implements NotificationTransport, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(WebhookTransport.class);

    private final ObjectMapper json = new ObjectMapper();

    private final HttpClient client;

    private final URI endpoint;

    private final String token;

    public WebhookTransport(String endpoint, String token) {
        this(ProductionSettings.https("NOTIFY_WEBHOOK_ENDPOINT", endpoint), token);
    }

    WebhookTransport(URI endpoint, String token) {
        if (!"127.0.0.1".equals(endpoint.getHost())) {
            ProductionSettings.https("NOTIFY_WEBHOOK_ENDPOINT", endpoint.toASCIIString());
        }
        if (endpoint.getRawQuery() != null || endpoint.getRawUserInfo() != null || endpoint.getRawFragment() != null) {
            throw new IllegalStateException("Webhook 使用固定地址，禁止凭据、片段或查询参数");
        }
        ProductionSettings.secret("NOTIFY_WEBHOOK_TOKEN", token);
        this.endpoint = endpoint;
        this.token = token;
        this.client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    }

    @Override
    public Channel channel() {
        return Channel.WEBHOOK;
    }

    @Override
    public DeliveryResult deliver(Notice notice) {
        if (notice.channel() != channel()) {
            throw new IllegalArgumentException("通知渠道不匹配");
        }
        try {
            var body = Map.of(
                "deliveryId", notice.deliveryId().toString(),
                "tenantId", Long.toString(notice.tenantId()),
                "recipientId", Long.toString(notice.recipientId()),
                "subject", notice.subject(),
                "body", notice.body()
            );
            var request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", notice.tenantId() + "-" + notice.deliveryId())
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)))
                .build();
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) {
                return DeliveryResult.ACCEPTED;
            }
            if (status == 429) {
                return DeliveryResult.RETRYABLE;
            }
            return status >= 500 || status == 408 ? DeliveryResult.UNKNOWN : DeliveryResult.REJECTED;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            log.warn("WEBHOOK_INTERRUPTED deliveryId={}", notice.deliveryId());
            return DeliveryResult.UNKNOWN;
        } catch (IOException error) {
            log.warn("WEBHOOK_UNCONFIRMED deliveryId={} errorType={}", notice.deliveryId(), error.getClass().getSimpleName());
            return DeliveryResult.UNKNOWN;
        }
    }

    @Override
    public void close() {
        client.close();
    }
}
