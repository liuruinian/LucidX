package com.lucidx.common.notify;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationTransportTest {
    @Test
    void webhookAuthenticatesUsesStableDeliveryIdAndRefusesRedirects() throws Exception {
        var token = UUID.randomUUID().toString();
        var id = UUID.randomUUID();
        var notice = new Notice(id, 31, 87, Channel.WEBHOOK, null, "标题", "消息");
        var attempts = new AtomicInteger();
        var responses = List.of(429, 202, 302, 500);
        var payloads = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/notify", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                if (!("Bearer " + token).equals(headers.getFirst("Authorization"))
                    || !("31-" + id).equals(headers.getFirst("Idempotency-Key"))) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                payloads.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                int response = responses.get(attempts.getAndIncrement());
                exchange.getResponseHeaders().add("Location", "/notify");
                exchange.sendResponseHeaders(response, -1);
            }
        });
        server.start();
        var endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/notify");

        try (var transport = new WebhookTransport(endpoint, token)) {
            assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.RETRYABLE);
            assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.ACCEPTED);
            assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.REJECTED);
            assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.UNKNOWN);

            assertThat(attempts).hasValue(4);
            assertThat(payloads).allMatch(value -> value.equals(payloads.getFirst()));
            var payload = new ObjectMapper().readTree(payloads.getFirst());
            assertThat(payload.get("tenantId").isTextual()).isTrue();
            assertThat(payload.get("recipientId").asText()).isEqualTo("87");
            assertThat(payload.get("body").asText()).isEqualTo("消息");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void neverSendsCredentialsOrContentWhenSmtpDoesNotOfferStartTls() throws Exception {
        var notice = new Notice(UUID.randomUUID(), 7, 8, Channel.SMTP, "recipient@example.invalid", "标题", "消息");
        var commands = new CopyOnWriteArrayList<String>();
        var address = InetAddress.getByName("127.0.0.1");

        try (var executor = Executors.newSingleThreadExecutor();
             var listener = new ServerSocket(0, 1, address)) {
            listener.setSoTimeout(5_000);
            var server = executor.submit(() -> {
                try (var socket = listener.accept()) {
                    socket.setSoTimeout(5_000);
                    var writer = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.US_ASCII);
                    var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                    writer.print("220 test server\r\n");
                    writer.flush();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        commands.add(line.split(" ", 2)[0]);
                        if (line.equals("QUIT")) {
                            writer.print("221 Bye\r\n");
                            writer.flush();
                            break;
                        }
                        writer.print("250-localhost\r\n250 AUTH LOGIN\r\n");
                        writer.flush();
                    }
                }
                return true;
            });
            var sender = new SmtpTransport(
                "127.0.0.1",
                listener.getLocalPort(),
                "sender@example.invalid",
                UUID.randomUUID().toString(),
                UUID.randomUUID().toString()
            );

            assertThat(sender.deliver(notice)).isEqualTo(DeliveryResult.RETRYABLE);
            assertThat(server.get(8, TimeUnit.SECONDS)).isTrue();
            assertThat(commands).contains("EHLO").doesNotContain("AUTH", "MAIL", "DATA");
        }
    }
}
