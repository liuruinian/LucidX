package com.lucidx.common.storage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import com.lucidx.common.storage.autoconfigure.StorageAutoConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class S3ObjectStoreTest {
    @Test
    void usesTheConfiguredBucketWithSignedRequestsAndPropagatesFailures() throws IOException {
        byte[] content = "object content".getBytes(StandardCharsets.UTF_8);
        var key = ObjectKey.generate(12L);
        var requests = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                String method = exchange.getRequestMethod();
                String signature = exchange.getRequestHeaders().getFirst("Authorization");
                if (signature == null || !signature.startsWith("AWS4-HMAC-SHA256 ")
                    || !exchange.getRequestURI().getPath().equals("/lucidx-test/" + key.value())) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                requests.add(method);
                if ("GET".equals(method)) {
                    exchange.sendResponseHeaders(200, content.length);
                    exchange.getResponseBody().write(content);
                } else if ("PUT".equals(method)) {
                    byte[] stored = exchange.getRequestBody().readAllBytes();
                    exchange.getResponseHeaders().add("ETag", "\"example\"");
                    exchange.sendResponseHeaders(java.util.Arrays.equals(stored, content) ? 200 : 400, -1);
                } else {
                    exchange.sendResponseHeaders(204, -1);
                }
            }
        });
        server.start();

        try {
            new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(StorageAutoConfiguration.class))
                .withPropertyValues(
                    "lucidx.storage.provider=s3",
                    "lucidx.storage.endpoint=http://127.0.0.1:" + server.getAddress().getPort(),
                    "lucidx.storage.bucket=lucidx-test",
                    "lucidx.storage.access-key=" + UUID.randomUUID(),
                    "lucidx.storage.secret-key=" + UUID.randomUUID()
                )
                .run(context -> {
                    var store = context.getBean(ObjectStore.class);
                    store.put(key, "text/plain", content.length, new ByteArrayInputStream(content));
                    try (var input = store.open(key)) {
                        assertThat(input.readAllBytes()).isEqualTo(content);
                    }
                    store.delete(key);

                    assertThat(requests).isEqualTo(List.of("PUT", "GET", "DELETE"));
                    assertThatThrownBy(() -> store.open(ObjectKey.generate(34L))).isInstanceOf(IOException.class);
                });
        } finally {
            server.stop(0);
        }
    }
}
