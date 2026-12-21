package com.lucidx.common.resilience;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.lucidx.common.resilience.autoconfigure.HttpResilienceAutoConfiguration;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;
import reactor.test.StepVerifier;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BoundedWebClientsTest {
	private final ReactiveWebApplicationContextRunner web = new ReactiveWebApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(HttpResilienceAutoConfiguration.class))
		.withPropertyValues("lucidx.http.minimum-calls=2", "lucidx.http.max-concurrent=1");

	@Test
	void transportFailureAfterReceivingOAuthPostDoesNotReplayTheRequest() {
		AtomicInteger calls = new AtomicInteger();
		DisposableServer server = HttpServer.create()
			.host("127.0.0.1")
			.port(0)
			.handle((request, response) -> request.receive().then(Mono.fromRunnable(() -> {
				calls.incrementAndGet();
				request.withConnection(connection -> connection.dispose());
			})))
			.bindNow();
		try {
			this.web.run(context -> {
				BoundedWebClients clients = context.getBean(BoundedWebClients.class);
				WebClient client = clients.build(Target.AUTH, WebClient.builder());
				Mono<String> exchange = client.post()
					.uri("http://127.0.0.1:" + server.port() + "/oauth2/token")
					.bodyValue("synthetic")
					.retrieve()
					.bodyToMono(String.class);

				assertThatThrownBy(() -> exchange.block(Duration.ofSeconds(4)))
					.isInstanceOf(WebClientRequestException.class);
				assertThat(calls).hasValue(1);
				assertThat(clients.available(Target.AUTH)).isOne();
			});
		}
		finally {
			server.disposeNow();
		}
	}

	@Test
	void twoServerErrorsTripOnlyThatTargetAndClientErrorsAreNotOutages() {
		AtomicInteger calls = new AtomicInteger();
		DisposableServer server = HttpServer.create()
			.host("127.0.0.1")
			.port(0)
			.handle((request, response) -> {
				calls.incrementAndGet();
				int status = request.uri().equals("/denied") ? 401 : 503;
				return response.status(status).sendString(Mono.just("downstream"));
			})
			.bindNow();
		try {
			this.web.run(context -> {
				BoundedWebClients clients = context.getBean(BoundedWebClients.class);
				String base = "http://127.0.0.1:" + server.port();
				WebClient auth = clients.build(Target.AUTH, WebClient.builder().baseUrl(base));
				WebClient gateway = clients.build(Target.GATEWAY, WebClient.builder().baseUrl(base));

				for (int index = 0; index < 2; index++) {
					assertThat(response(auth, "/denied").block()).isEqualTo("401 downstream");
					assertThat(response(gateway, "/broken").block()).isEqualTo("503 downstream");
				}
				assertThat(clients.state(Target.AUTH)).isEqualTo(CircuitBreaker.State.CLOSED);
				assertThat(clients.state(Target.GATEWAY)).isEqualTo(CircuitBreaker.State.OPEN);
				assertThatThrownBy(() -> response(gateway, "/broken").block())
					.isInstanceOf(CallNotPermittedException.class);
				assertThat(calls).hasValue(4);
				assertThat(clients.available(Target.GATEWAY)).isOne();
			});
		}
		finally {
			server.disposeNow();
		}
	}

	@Test
	void streamingBodyHoldsPermitUntilCancellationAndReleasesItExactlyOnce() {
		Sinks.One<Boolean> subscribed = Sinks.<Boolean>one();
		DisposableServer server = HttpServer.create()
			.host("127.0.0.1")
			.port(0)
			.handle((request, response) -> response.sendHeaders()
				.then(Mono.defer(() -> {
					subscribed.tryEmitValue(true);
					return Mono.never();
				})))
			.bindNow();
		try {
			this.web.run(context -> {
				BoundedWebClients clients = context.getBean(BoundedWebClients.class);
				String base = "http://127.0.0.1:" + server.port();
				WebClient client = clients.build(Target.GATEWAY, WebClient.builder().baseUrl(base));
				Sinks.One<Boolean> received = Sinks.<Boolean>one();
				Disposable holding = client.get().uri("/slow").exchangeToMono(result -> {
					received.tryEmitValue(true);
					return result.bodyToMono(String.class);
				}).subscribe();

				try {
					assertThat(subscribed.asMono().block(Duration.ofSeconds(3))).isTrue();
					assertThat(received.asMono().block(Duration.ofSeconds(3))).isTrue();
					assertThat(clients.available(Target.GATEWAY)).isZero();
					assertThatThrownBy(() -> response(client, "/second").block())
						.isInstanceOf(BulkheadFullException.class);
				}
				finally {
					holding.dispose();
				}

				org.awaitility.Awaitility.await()
					.atMost(Duration.ofSeconds(3))
					.untilAsserted(() -> assertThat(clients.available(Target.GATEWAY)).isOne());
				assertThat(clients.state(Target.GATEWAY)).isEqualTo(CircuitBreaker.State.CLOSED);
			});
		}
		finally {
			server.disposeNow();
		}
	}

	@Test
	void slowResponseTimesOutAndConnectionPoolIsDisposedWithTheContext() {
		DisposableServer server = HttpServer.create()
			.host("127.0.0.1")
			.port(0)
			.handle((request, response) -> Mono.never())
			.bindNow();
		AtomicReference<BoundedWebClients> created =
				new java.util.concurrent.atomic.AtomicReference<BoundedWebClients>();
		try {
			this.web.withPropertyValues("lucidx.http.response-timeout-ms=200")
				.run(context -> {
					BoundedWebClients clients = context.getBean(BoundedWebClients.class);
					created.set(clients);
					String url = "http://127.0.0.1:" + server.port();
					WebClient client = clients.build(Target.AUTH, WebClient.builder().baseUrl(url));

					StepVerifier.create(response(client, "/slow"))
						.expectError(WebClientRequestException.class)
						.verify(Duration.ofSeconds(4));
					assertThat(clients.available(Target.AUTH)).isOne();
				});
			assertThat(created.get().isClosed()).isTrue();
		}
		finally {
			server.disposeNow();
		}
	}

	private Mono<String> response(WebClient client, String path) {
		return client.get()
			.uri(path)
			.exchangeToMono(result -> result.bodyToMono(String.class)
				.map(text -> result.statusCode().value() + " " + text));
	}
}
