package com.lucidx.common.resilience;

import java.time.Duration;

import com.lucidx.common.resilience.autoconfigure.HttpResilienceAutoConfiguration;
import io.netty.handler.codec.http.HttpHeaders;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.web.reactive.function.client.WebClient;

import static org.assertj.core.api.Assertions.assertThat;

class WebClientTraceTest {
	private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";

	@Test
	void usesSubscriptionTraceForInternalRequestsOnly() {
		DisposableServer server = HttpServer.create()
			.host("127.0.0.1")
			.port(0)
			.handle((request, response) -> {
				HttpHeaders incoming = request.requestHeaders();
				String result = incoming.get("X-Lx-Trace-Id") + "|" + incoming.get("traceparent");

				return response.sendString(Mono.just(result));
			})
			.bindNow();
		try {
			new ReactiveWebApplicationContextRunner()
				.withConfiguration(AutoConfigurations.of(HttpResilienceAutoConfiguration.class))
				.run(context -> {
					BoundedWebClients clients = context.getBean(BoundedWebClients.class);
					WebClient client = clients.build(Target.GATEWAY, WebClient.builder());
					Mono<String> exchange = client.get()
						.uri("http://127.0.0.1:" + server.port())
						.header("X-Lx-Trace-Id", "forged")
						.header("traceparent", "caller")
						.retrieve()
						.bodyToMono(String.class);

					String traced = exchange.contextWrite(ctx -> ctx.put("lucidx.traceId", TRACE_ID))
						.block(Duration.ofSeconds(4));

					assertThat(traced).matches(TRACE_ID + "\\|00-" + TRACE_ID + "-[a-f0-9]{16}-00");
					assertThat(exchange.block(Duration.ofSeconds(4))).isEqualTo("null|null");
				});
		}
		finally {
			server.disposeNow();
		}
	}
}
