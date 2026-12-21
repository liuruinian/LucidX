package com.lucidx.test.support.health;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServiceHealthContractIntegrationTest {

    @Test
    void checksRootHealthEvenWhenOneComponentIsUp() throws Exception {
        var body = new AtomicReference<>("{\"status\":\"DOWN\",\"components\":{\"db\":{\"status\":\"UP\"}}}");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/actuator/health", exchange -> {
            try (exchange) {
                byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort();
            assertThatThrownBy(() -> ServiceHealthContract.assertHealth(url)).isInstanceOf(AssertionError.class);
            body.set("{ \"status\" : \"UP\" }");
            ServiceHealthContract.assertHealth(url);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void isolatedServicesUseReachableDatabaseAndRedisClusterEndpoints() throws Exception {
        var settings = new HashMap<String, Supplier<Object>>();
        ServiceHealthContract.common(settings::put);
        ServiceHealthContract.postgres(settings::put);
        ServiceHealthContract.redis(settings::put);
        assertThat(settings.get("spring.cloud.nacos.discovery.enabled").get()).isEqualTo(false);
        try (var db = DriverManager.getConnection(
            settings.get("spring.datasource.url").get().toString(),
            settings.get("spring.datasource.username").get().toString(),
            settings.get("spring.datasource.password").get().toString());
             var statement = db.createStatement()) {
            statement.execute("CREATE SCHEMA IF NOT EXISTS lx_health");
            assertThat(db.getSchema()).isEqualTo("lx_health");
        }
        String[] node = settings.get("spring.data.redis.cluster.nodes").get().toString().split(":");
        try (Socket redis = new Socket(node[0], Integer.parseInt(node[1]))) {
            redis.setSoTimeout(5000);
            redis.getOutputStream().write("MSET {one}:a 1 {one}:b 2\r\nMGET {one}:a {two}:b\r\n"
                .getBytes(StandardCharsets.US_ASCII));
            var in = new BufferedReader(new InputStreamReader(redis.getInputStream(), StandardCharsets.US_ASCII));
            assertThat(in.readLine()).isEqualTo("+OK");
            assertThat(in.readLine()).startsWith("-CROSSSLOT");
        }
    }
}
