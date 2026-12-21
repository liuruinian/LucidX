package com.lucidx.gateway.limit;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.lucidx.common.resilience.HttpResilienceProperties;
import com.lucidx.common.resilience.Target;
import org.junit.jupiter.api.Test;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import org.springframework.cloud.gateway.route.Route;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

class RouteAdmissionFilterTest {
	private static final Map<String, Object> POLICY =
		Map.of("lx-rate", "30", "lx-burst", 40, "lx-concurrency", 1);

	private static MockServerWebExchange request(String route, Map<String, Object> metadata) {
		MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/test"));
		exchange.getAttributes().put(GATEWAY_ROUTE_ATTR, Route.async().id(route).uri("http://localhost")
			.metadata(metadata).asyncPredicate(ex -> Mono.just(true)).build());
		return exchange;
	}

	private RouteAdmissionFilter filter(Mono<Boolean> decision) {
		HttpResilienceProperties limits = mock(HttpResilienceProperties.class);
		when(limits.totalTimeout(Target.GATEWAY)).thenReturn(Duration.ofSeconds(120));
		return new RouteAdmissionFilter(ex -> Mono.just("tenant:1:user:2"), (route, key, rate, burst) -> {
			assertThat(key).isEqualTo("tenant:1:user:2");
			assertThat(rate).isEqualTo(30);
			assertThat(burst).isEqualTo(40);
			return decision;
		}, limits);
	}

	@Test
	void errorsEmptyDecisionsAndInvalidMetadataAreFailClosed() {
		rejected(Mono.empty(), HttpStatus.SERVICE_UNAVAILABLE);
		rejected(Mono.error(new IllegalStateException("down")), HttpStatus.SERVICE_UNAVAILABLE);
		rejected(Mono.just(false), HttpStatus.TOO_MANY_REQUESTS);

		for (Map<String, Object> invalid : java.util.List.of(Map.<String, Object>of(), Map.<String,
				Object>of("lx-rate", -1))) {
			MockServerWebExchange exchange = request("system", invalid);

			filter(Mono.just(true)).filter(exchange, this::unexpectedForward).block();

			assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
		}
	}

	private void rejected(Mono<Boolean> decision, HttpStatus status) {
		MockServerWebExchange exchange = request("system", POLICY);

		filter(decision).filter(exchange, this::unexpectedForward).block();

		assertThat(exchange.getResponse().getStatusCode()).isEqualTo(status);
		assertThat(exchange.getResponse().getHeaders().getFirst("Retry-After")).isEqualTo("1");
	}

	private Mono<Void> unexpectedForward(org.springframework.web.server.ServerWebExchange exchange) {
		throw new AssertionError("拒绝请求不得到达下游");
	}

	@Test
	void deadlineCancelsSlowUpstreamAndReleasesRouteCapacity() {
		RouteAdmissionFilter filter = filter(Mono.just(true));
		MockServerWebExchange slow = request("system", POLICY);
		AtomicInteger calls = new AtomicInteger();

		StepVerifier.withVirtualTime(() -> filter.filter(slow, ignored ->
				Mono.<Void>never().doOnCancel(calls::incrementAndGet)))
			.thenAwait(Duration.ofSeconds(120))
			.expectComplete()
			.verify(Duration.ofSeconds(3));

		assertThat(calls.get()).isOne();
		assertThat(slow.getResponse().getStatusCode()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
		assertThat(slow.getResponse().getHeaders().getCacheControl()).isEqualTo("no-store");
		filter.filter(request("system", POLICY), ignored -> Mono.fromRunnable(calls::incrementAndGet))
			.block(Duration.ofSeconds(2));
		assertThat(calls.get()).isEqualTo(2);
	}

	@Test
	void deadlineAfterCommitAbortsAndNeverAppendsAnErrorDocument() {
		RouteAdmissionFilter filter = filter(Mono.just(true));
		MockServerWebExchange slow = request("system", POLICY);
		slow.getResponse().setStatusCode(HttpStatus.OK);

		StepVerifier.withVirtualTime(() -> filter.filter(slow,
				current -> current.getResponse().setComplete().then(Mono.never())))
			.thenAwait(Duration.ofSeconds(120))
			.expectError(java.util.concurrent.TimeoutException.class)
			.verify(Duration.ofSeconds(3));

		assertThat(slow.getResponse().getStatusCode()).isEqualTo(HttpStatus.OK);
	}

	@Test
	void concurrencyIsPerRouteAndReleasedOnCancellationErrorsAndSuccess() {
		RouteAdmissionFilter filter = filter(Mono.just(true));
		Disposable first = filter.filter(request("a", POLICY), ex -> Mono.never()).subscribe();
		MockServerWebExchange rejected = request("a", POLICY);
		AtomicInteger calls = new AtomicInteger();

		filter.filter(rejected, this::unexpectedForward).block();
		assertThat(rejected.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
		filter.filter(request("b", POLICY), ex -> Mono.fromRunnable(calls::incrementAndGet)).block();
		first.dispose();
		Mono<Void> failingRequest = filter.filter(request("a", POLICY), ex -> {
			throw new IllegalStateException("downstream");
		});
		StepVerifier.create(failingRequest)
			.expectErrorMessage("downstream")
			.verify();

		for (int attempt = 0; attempt < 2; attempt++) {
			filter.filter(request("a", POLICY), ex -> Mono.fromRunnable(calls::incrementAndGet)).block();
		}
		assertThat(calls).hasValue(3);
	}
}
