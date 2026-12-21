package com.lucidx.common.notify;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationTransportTest {
	@Test
	void webhookAuthenticatesUsesStableDeliveryIdAndRefusesRedirects() throws Exception {
		String token = UUID.randomUUID().toString();
		UUID id = UUID.randomUUID();
		Notice notice = new Notice(id, 31, 87, Channel.WEBHOOK, null, "标题", "消息");
		AtomicInteger attempts = new AtomicInteger();
		List<Integer> responses = List.of(429, 202, 302, 500);
		List<String> payloads = new CopyOnWriteArrayList<String>();
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/notify", exchange -> {
			try (exchange) {
				Headers headers = exchange.getRequestHeaders();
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
		URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/notify");

		try (WebhookTransport transport = new WebhookTransport(endpoint, token)) {
			assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.RETRYABLE);
			assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.ACCEPTED);
			assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.REJECTED);
			assertThat(transport.deliver(notice)).isEqualTo(DeliveryResult.UNKNOWN);

			assertThat(attempts).hasValue(4);
			assertThat(payloads).allMatch(value -> value.equals(payloads.getFirst()));
			JsonNode payload = new ObjectMapper().readTree(payloads.getFirst());
			assertThat(payload.get("tenantId").isTextual()).isTrue();
			assertThat(payload.get("recipientId").asText()).isEqualTo("87");
			assertThat(payload.get("body").asText()).isEqualTo("消息");
		}
		finally {
			server.stop(0);
		}
	}

	@Test
	void neverSendsCredentialsOrContentWhenSmtpDoesNotOfferStartTls() throws Exception {
		Notice notice = new Notice(UUID.randomUUID(), 7, 8, Channel.SMTP, "recipient@example.invalid", "标题", "消息");
		List<String> commands = new CopyOnWriteArrayList<String>();
		InetAddress address = InetAddress.getByName("127.0.0.1");

		try (ExecutorService executor = Executors.newSingleThreadExecutor();
			ServerSocket listener = new ServerSocket(0, 1, address)) {
			listener.setSoTimeout(5_000);
			Future<Boolean> server = executor.submit(() -> {
				try (Socket socket = listener.accept()) {
					socket.setSoTimeout(5_000);
					PrintWriter writer = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.US_ASCII);
					BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(),
							StandardCharsets.US_ASCII));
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
			SmtpTransport sender = new SmtpTransport(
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
