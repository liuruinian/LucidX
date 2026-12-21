package com.lucidx.common.resilience;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;

import static org.assertj.core.api.Assertions.assertThat;

class ResponseDeadlineTest {
	private final ClientRequest request = ClientRequest
		.create(HttpMethod.GET, URI.create("https://example.invalid/"))
		.build();

	private final CircuitBreaker breaker = CircuitBreaker.ofDefaults("read");

	private final Bulkhead permits = Bulkhead.ofDefaults("read");

	private final ResponseGuard guard = new ResponseGuard(this.permits, this.breaker,
		Duration.ofSeconds(15));

	@Test
	void filterWhenSlowChunksKeepArrivingHonorsOneDeadlineIncludingHeaders() {
		int available = this.permits.getMetrics().getAvailableConcurrentCalls();
		AtomicInteger chunks = new AtomicInteger();
		AtomicBoolean cancelled = new AtomicBoolean();

		StepVerifier.withVirtualTime(() -> this.guard.filter(this.request, ignored ->
				Mono.delay(Duration.ofSeconds(12)).map(sequence -> dripping(cancelled)))
			.flatMap(response -> response.bodyToFlux(DataBuffer.class)
				.doOnNext(buffer -> {
					chunks.incrementAndGet();
					DataBufferUtils.release(buffer);
				})
				.then()))
			.thenAwait(Duration.ofSeconds(15))
			.expectError(TimeoutException.class)
			.verify(Duration.ofSeconds(3));

		assertThat(chunks.get()).isBetween(2, 3);
		assertThat(cancelled).isTrue();
		assertThat(this.breaker.getMetrics().getNumberOfFailedCalls()).isOne();
		assertThat(this.permits.getMetrics().getAvailableConcurrentCalls()).isEqualTo(available);
	}

	@Test
	void filterWhenNoHeadersArriveCancelsOnceAndReturnsThePermit() {
		int available = this.permits.getMetrics().getAvailableConcurrentCalls();
		AtomicInteger cancelled = new AtomicInteger();

		StepVerifier.withVirtualTime(() -> this.guard.filter(this.request, ignored ->
				Mono.<ClientResponse>never().doOnCancel(cancelled::incrementAndGet)))
			.thenAwait(Duration.ofSeconds(15))
			.expectError(TimeoutException.class)
			.verify(Duration.ofSeconds(3));

		assertThat(cancelled.get()).isOne();
		assertThat(this.breaker.getMetrics().getNumberOfFailedCalls()).isOne();
		assertThat(this.permits.getMetrics().getAvailableConcurrentCalls()).isEqualTo(available);
	}

	private ClientResponse dripping(AtomicBoolean cancelled) {
		Flux<DataBuffer> body = Flux.interval(Duration.ofSeconds(1))
			.<DataBuffer>map(sequence -> DefaultDataBufferFactory.sharedInstance.wrap(new byte[]{1}))
			.doOnCancel(() -> cancelled.set(true));
		return ClientResponse.create(HttpStatus.OK).body(body).build();
	}
}
