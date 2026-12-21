package com.lucidx.test.support.health;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import com.jayway.jsonpath.JsonPath;
import com.lucidx.test.support.container.LxPostgresContainer;
import com.lucidx.test.support.container.LxRedisCluster;
import org.junit.jupiter.api.Test;

import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Boot the actual application on loopback. An opted-in deployed endpoint is checked as well. */
public abstract class ServiceHealthContract {
	private static final String METRICS_TOKEN = java.util.UUID.randomUUID().toString();

	private final int port;

	private final String service;

	protected ServiceHealthContract(Environment environment) {
		this.port = environment.getRequiredProperty("local.server.port", Integer.class);
		this.service = environment.getRequiredProperty("spring.application.name");
	}

	@DynamicPropertySource
	static void common(DynamicPropertyRegistry registry) {
		registry.add("lucidx.metrics.enabled", () -> true);
		registry.add("lucidx.metrics.port", () -> 0);
		registry.add("lucidx.metrics.token", () -> METRICS_TOKEN);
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
		assertHealth("http://127.0.0.1:" + this.port);
		if (Boolean.getBoolean("lucidx.integration.enabled")) {
			String name = this.service.substring("lucidx-".length());
			int deployedPort = switch (name) {
				case "gateway" -> 8080;
				case "auth" -> 8081;
				case "system" -> 8082;
				case "bff" -> 8083;
				default -> throw new IllegalArgumentException(this.service);
			};
			assertHealth(System.getProperty("lucidx.integration." + name + "-url", "http://127.0.0.1:" + deployedPort));
		}
	}

	protected void assertPrivateMetrics(int metricsPort, String... required) throws Exception {
		assertNotEquals(this.port, metricsPort);
		try (HttpClient http = HttpClient.newHttpClient()) {
			HttpRequest external = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + this.port
					+ "/actuator/prometheus"))
				.timeout(Duration.ofSeconds(5))
				.GET()
				.build();
			assertNotEquals(200, http.send(external, HttpResponse.BodyHandlers.discarding()).statusCode());

			HttpRequest.Builder request = HttpRequest
					.newBuilder(URI.create("http://127.0.0.1:" + metricsPort + "/metrics"))
				.timeout(Duration.ofSeconds(5))
				.GET();
			assertEquals(401, http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode());
			HttpRequest authorized = request.header("Authorization", "Bearer " + METRICS_TOKEN).build();
			HttpResponse<String> result = http.send(authorized, HttpResponse.BodyHandlers.ofString());
			assertEquals(200, result.statusCode());
			assertTrue(result.body().contains("jvm_threads_live_threads"));
			assertTrue(result.body().contains("jvm_memory_used_bytes"));
			for (String metric : required) {
				assertTrue(result.body().contains(metric), metric);
			}
		}
	}

	static void assertHealth(String baseUrl) throws Exception {
		try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
			HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/actuator/health"))
				.timeout(Duration.ofSeconds(15)).header("Accept", "application/json").GET().build();
			HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
			assertEquals(200, response.statusCode());
			assertEquals("UP", JsonPath.parse(response.body()).read("$.status", String.class));
		}
	}
}
