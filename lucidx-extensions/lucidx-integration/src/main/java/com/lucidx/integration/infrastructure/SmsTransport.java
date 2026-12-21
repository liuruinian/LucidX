package com.lucidx.integration.infrastructure;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import tools.jackson.databind.json.JsonMapper;

import com.lucidx.common.core.config.ProductionSettings;
import com.lucidx.common.notify.Channel;
import com.lucidx.common.notify.DeliveryResult;
import com.lucidx.common.notify.Notice;
import com.lucidx.common.notify.NotificationTransport;

/** 供固定短信网关使用的 JSON 协议。接收方须按 Idempotency-Key 去重。 */
public final class SmsTransport implements NotificationTransport, AutoCloseable {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final URI endpoint;

    private final String token;

    private final HttpClient client;

    public SmsTransport(String target, String token, boolean production) {
        ProductionSettings.secret("短信网关令牌", token);
        this.endpoint = endpoint(target, production);
        this.token = token;
        this.client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    }

    @Override
    public Channel channel() {
        return Channel.SMS;
    }

    @Override
    public DeliveryResult deliver(Notice notice) {
        if (notice.channel() != channel()) {
            throw new IllegalArgumentException("短信渠道不匹配");
        }
        var payload = Map.of("to", notice.address(), "text", notice.body());
        var request = HttpRequest.newBuilder(endpoint)
            .timeout(Duration.ofSeconds(10))
            .header("Authorization", "Bearer " + token)
            .header("Idempotency-Key", notice.tenantId() + "-" + notice.deliveryId())
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(payload)))
            .build();
        try {
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) {
                return DeliveryResult.ACCEPTED;
            }
            if (status == 429) {
                return DeliveryResult.RETRYABLE;
            }
            return status == 408 || status >= 500 ? DeliveryResult.UNKNOWN : DeliveryResult.REJECTED;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return DeliveryResult.UNKNOWN;
        } catch (IOException uncertain) {
            return DeliveryResult.UNKNOWN;
        }
    }

    @Override
    public void close() {
        client.close();
    }

    private static URI endpoint(String target, boolean production) {
        if (!production && target != null && target.matches("http://127\\.0\\.0\\.1:[1-9][0-9]{0,4}/send")) {
            var local = URI.create(target);
            if (local.getPort() <= 65535) {
                return local;
            }
        }
        URI destination = ProductionSettings.https("短信网关", target);
        if (destination.getRawQuery() != null) {
            throw new IllegalStateException("短信地址不接受查询串");
        }
        return destination;
    }
}
