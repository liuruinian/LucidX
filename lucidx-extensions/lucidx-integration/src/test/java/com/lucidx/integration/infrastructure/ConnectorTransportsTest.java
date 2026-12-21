package com.lucidx.integration.infrastructure;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import com.lucidx.common.notify.Channel;
import com.lucidx.common.notify.DeliveryResult;
import com.lucidx.common.notify.Notice;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectorTransportsTest {
    @Test
    void archiveWritesPrivateUtf8ObjectsAndReusesTheDeliveryPath() {
        var store = new CapturingStore();
        var sender = new ArchiveTransport(store);
        var notice = notice(Channel.ARCHIVE);

        assertThat(sender.deliver(notice)).isEqualTo(DeliveryResult.ACCEPTED);
        var key = store.key;
        assertThat(key.tenantId()).isEqualTo(27);
        assertThat(store.body).contains("状态授权");
        assertThat(sender.deliver(notice)).isEqualTo(DeliveryResult.ACCEPTED);
        assertThat(store.key).isEqualTo(key);

        store.offline = true;
        assertThat(sender.deliver(notice)).isEqualTo(DeliveryResult.RETRYABLE);
        assertThatThrownBy(() -> sender.deliver(notice(Channel.SMS))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fixedSmsEndpointGetsOneRecipientAndAnIdempotencyKeyAndCannotRedirect() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new AtomicInteger();
        var status = new AtomicInteger(202);
        var token = UUID.randomUUID().toString();
        var notice = notice(Channel.SMS);
        server.createContext("/send", exchange -> {
            try (exchange) {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                var headers = exchange.getRequestHeaders();
                if (!("Bearer " + token).equals(headers.getFirst("Authorization"))
                    || !("27-" + notice.deliveryId()).equals(headers.getFirst("Idempotency-Key"))
                    || !body.contains("+12025550108") || !body.contains("状态授权")) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                calls.incrementAndGet();
                exchange.getResponseHeaders().add("Location", "/other");
                exchange.sendResponseHeaders(status.get(), -1);
            }
        });
        server.start();
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/send";
        try (var transport = new SmsTransport(endpoint, token, false)) {
            assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.ACCEPTED);
            status.set(429);
            assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.RETRYABLE);
            status.set(307);
            assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.REJECTED);
            status.set(503);
            assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.UNKNOWN);
            assertThat(calls.get()).isEqualTo(4);
            assertThatThrownBy(() -> transport.deliver(notice(Channel.ARCHIVE))).isInstanceOf(IllegalArgumentException.class);
        } finally {
            server.stop(0);
        }
        assertThatThrownBy(() -> new SmsTransport(endpoint, token, true)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new SmsTransport("https://example.org/send?token=unsafe", token, true))
            .isInstanceOf(IllegalStateException.class);
    }

    private static Notice notice(Channel channel) {
        String phone = channel == Channel.SMS ? "+12025550108" : null;
        return new Notice(UUID.randomUUID(), 27, 28, channel, phone, "回执", "状态授权成功");
    }

    private static final class CapturingStore implements ObjectStore {
        private ObjectKey key;

        private String body;

        private boolean offline;

        @Override
        public void put(ObjectKey key, String type, long size, InputStream source) throws IOException {
            if (offline) {
                throw new IOException("存储不可用");
            }
            byte[] bytes = source.readAllBytes();
            assertThat(bytes).hasSize(Math.toIntExact(size));
            assertThat(type).isEqualTo("text/plain");
            this.key = key;
            body = new String(bytes, StandardCharsets.UTF_8);
        }

        @Override
        public InputStream open(ObjectKey key) {
            return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void delete(ObjectKey key) {
            throw new AssertionError("归档回执应由保留策略管理");
        }
    }
}
