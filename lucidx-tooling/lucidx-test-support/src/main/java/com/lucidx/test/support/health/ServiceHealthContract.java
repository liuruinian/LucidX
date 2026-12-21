package com.lucidx.test.support.health;

import com.lucidx.test.support.container.LxPostgresContainer;
import com.lucidx.test.support.container.LxRedisCluster;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Boot the actual application on loopback. An opted-in deployed endpoint is checked as well. */
public abstract class ServiceHealthContract {
    @Value("${local.server.port}")
    private int port;

    @Value("${spring.application.name}")
    private String service;

    @DynamicPropertySource
    static void common(DynamicPropertyRegistry registry) {
        registry.add("server.address", () -> "127.0.0.1");
        registry.add("spring.cloud.nacos.config.enabled", () -> false);
        registry.add("spring.cloud.nacos.discovery.enabled", () -> false);
        registry.add("spring.cloud.nacos.server-addr", () -> "127.0.0.1:1");
        registry.add("lucidx.apikey.reconcile-enabled", () -> false);
    }

    protected static void redis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.cluster.nodes", LxRedisCluster::address);
        registry.add("spring.data.redis.cluster.max-redirects", () -> 3);
    }

    protected static void postgres(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> LxPostgresContainer.jdbcUrl() + "&currentSchema=lx_health");
        registry.add("spring.datasource.username", LxPostgresContainer::username);
        registry.add("spring.datasource.password", LxPostgresContainer::password);
        registry.add("spring.flyway.schemas", () -> "lx_health");
        registry.add("spring.flyway.default-schema", () -> "lx_health");
        registry.add("spring.datasource.hikari.schema", () -> "lx_health");
    }

    @Test
    protected void actuatorHealthShouldBeUp() throws Exception {
        assertHealth("http://127.0.0.1:" + port);
        if (Boolean.getBoolean("lucidx.integration.enabled")) {
            String name = service.substring("lucidx-".length());
            int deployedPort = switch (name) {
                case "gateway" -> 8080;
                case "auth" -> 8081;
                case "system" -> 8082;
                case "bff" -> 8083;
                default -> throw new IllegalArgumentException(service);
            };
            assertHealth(System.getProperty("lucidx.integration." + name + "-url", "http://127.0.0.1:" + deployedPort));
        }
    }

    static void assertHealth(String baseUrl) throws Exception {
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            var request = HttpRequest.newBuilder(URI.create(baseUrl + "/actuator/health"))
                .timeout(Duration.ofSeconds(15)).header("Accept", "application/json").GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertEquals("UP", JsonPath.parse(response.body()).read("$.status", String.class));
        }
    }
}
