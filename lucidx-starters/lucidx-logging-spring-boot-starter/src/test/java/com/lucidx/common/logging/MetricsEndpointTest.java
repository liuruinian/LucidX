package com.lucidx.common.logging;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.lucidx.common.logging.autoconfigure.LxMetricsAutoConfiguration;
import com.lucidx.common.logging.metrics.MetricsEndpoint;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class MetricsEndpointTest {
	private static final String TOKEN = UUID.randomUUID().toString();

	private static final String TOKEN_PROPERTY = "lucidx.metrics.token=";

	private final WebApplicationContextRunner web = new WebApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(LxMetricsAutoConfiguration.class))
		.withBean(PrometheusMeterRegistry.class, () -> new PrometheusMeterRegistry(PrometheusConfig.DEFAULT))
		.withPropertyValues("lucidx.metrics.port=0");

	@Test
	void defaultIsDisabledAndNoPrometheusDependencyIsRequired() {
		this.web.run(context -> assertThat(context).doesNotHaveBean(MetricsEndpoint.class));
		new WebApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(LxMetricsAutoConfiguration.class))
			.withClassLoader(new FilteredClassLoader("io.micrometer.prometheusmetrics"))
			.run(context -> assertThat(context).doesNotHaveBean("lxMetricsEndpoint"));
	}

	@Test
	void missingSecretAndUnsafeSettingsFailClosed() {
		WebApplicationContextRunner enabled = this.web.withPropertyValues("lucidx.metrics.enabled=true");
		enabled.run(context -> assertThat(context).hasFailed());
		enabled.withPropertyValues(TOKEN_PROPERTY + TOKEN.substring(0, 6))
			.run(context -> assertThat(context).hasFailed());

		WebApplicationContextRunner secured = enabled.withPropertyValues(TOKEN_PROPERTY + TOKEN);
		for (String property : new String[]{"port=65536", "address=0.0.0.0;invalid"}) {
			secured.withPropertyValues("lucidx.metrics." + property)
				.run(context -> assertThat(context).hasFailed());
		}
	}

	@Test
	void customEndpointConstructorRequiresItsOwnCredential() {
		PrometheusMeterRegistry registry = mock(PrometheusMeterRegistry.class);
		assertThatThrownBy(() -> new MetricsEndpoint(registry, "127.0.0.1", 0, ""))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void honorsCustomEndpoint() {
		MetricsEndpoint endpoint = mock(MetricsEndpoint.class);
		this.web.withPropertyValues("lucidx.metrics.enabled=true")
			.withBean(MetricsEndpoint.class, () -> endpoint)
			.run(context -> assertThat(context.getBean(MetricsEndpoint.class)).isSameAs(endpoint));
	}

	@Test
	void requiresTheDedicatedCredentialAndStopsListeningAtShutdown() throws Exception {
		AtomicInteger bound = new AtomicInteger();
		try (HttpClient http = HttpClient.newHttpClient()) {
			this.web.withPropertyValues("lucidx.metrics.enabled=true", TOKEN_PROPERTY + TOKEN)
				.run(context -> {
					int port = context.getBean(MetricsEndpoint.class).port();
					bound.set(port);
					PrometheusMeterRegistry registry = context.getBean(PrometheusMeterRegistry.class);
					registry.counter("lucidx.delivery", "source", "AUTH").increment();

					assertThat(request(http, port, "/metrics", null, "GET").statusCode()).isEqualTo(401);
					assertThat(request(http, port, "/metrics", TOKEN + "x", "GET").statusCode()).isEqualTo(401);
					assertThat(request(http, port, "/metrics", TOKEN, "POST").statusCode()).isEqualTo(405);
					assertThat(request(http, port, "/metrics/extra", TOKEN, "GET").statusCode()).isEqualTo(404);
					assertThat(request(http, port, "/metrics?probe=forbidden", TOKEN, "GET").statusCode())
						.isEqualTo(404);

					HttpResponse<String> response = request(http, port, "/metrics", TOKEN, "GET");
					assertThat(response.statusCode()).isEqualTo(200);
					assertThat(response.headers().firstValue("cache-control")).contains("no-store");
					assertThat(response.body()).contains("lucidx_delivery_total", "AUTH").doesNotContain(TOKEN);
				});

			assertThatThrownBy(() -> request(http, bound.get(), "/metrics", TOKEN, "GET"))
				.isInstanceOf(IOException.class);
		}
	}

	private HttpResponse<String> request(HttpClient client, int port, String path, String token, String method)
		throws IOException, InterruptedException {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
			.timeout(Duration.ofSeconds(3))
			.method(method, HttpRequest.BodyPublishers.noBody());
		if (token != null) {
			builder.header("Authorization", "Bearer " + token);
		}
		return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
	}
}
