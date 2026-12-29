package com.lucidx.common.resilience;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.netty.channel.ChannelOption;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;

public final class BoundedWebClients implements AutoCloseable {
	private final HttpResilienceProperties properties;

	private final Map<Target, Endpoint> endpoints = new EnumMap<>(Target.class);

	private boolean closed;

	public BoundedWebClients(HttpResilienceProperties properties) {
		this.properties = properties;
	}

	public WebClient build(Target target, WebClient.Builder builder) {
		Endpoint endpoint = endpoint(target);
		return builder.clone()
			.clientConnector(endpoint.connector())
			.filter(new InternalTraceHeaders())
			.filter(new ResponseGuard(endpoint.isolation(), endpoint.breaker(),
				this.properties.totalTimeout(target)))
			.build();
	}

	public synchronized int available(Target target) {
		Endpoint existing = this.endpoints.get(target);
		return existing == null ? this.properties.maxConcurrent() :
			existing.isolation().getMetrics().getAvailableConcurrentCalls();
	}

	public synchronized CircuitBreaker.State state(Target target) {
		Endpoint existing = this.endpoints.get(target);
		return existing == null ? CircuitBreaker.State.CLOSED : existing.breaker().getState();
	}

	private synchronized Endpoint endpoint(Target target) {
		if (this.closed) {
			throw new IllegalStateException("HTTP 连接池已关闭");
		}
		return this.endpoints.computeIfAbsent(target, this::create);
	}

	private Endpoint create(Target target) {
		String name = "lx-" + target.name().toLowerCase(Locale.ROOT);
		ConnectionProvider pool = ConnectionProvider.builder(name)
			.maxConnections(this.properties.maxConnections())
			.pendingAcquireMaxCount(this.properties.maxPending())
			.pendingAcquireTimeout(Duration.ofMillis(this.properties.acquireTimeoutMs()))
			.maxIdleTime(Duration.ofSeconds(20))
			.maxLifeTime(Duration.ofMinutes(5))
			.evictInBackground(Duration.ofSeconds(30))
			.build();
		int timeout = target == Target.GATEWAY || target == Target.AI_GATEWAY ? this.properties.streamTimeoutMs() :
			this.properties.responseTimeoutMs();
		HttpClient http = HttpClient.create(pool)
			.option(ChannelOption.CONNECT_TIMEOUT_MILLIS, this.properties.connectTimeoutMs())
			.responseTimeout(Duration.ofMillis(timeout))
			.followRedirect(false)
			.disableRetry(true);
		return new Endpoint(
			pool,
			new ReactorClientHttpConnector(http),
			Bulkhead.of(name, this.properties.bulkhead()),
			CircuitBreaker.of(name, this.properties.circuitBreaker())
		);
	}

	public synchronized boolean isClosed() {
		return this.closed;
	}

	@Override
	public synchronized void close() {
		this.closed = true;
		for (Endpoint endpoint : this.endpoints.values()) {
			endpoint.pool().dispose();
		}
		this.endpoints.clear();
	}

	private record Endpoint(
		ConnectionProvider pool,
		ReactorClientHttpConnector connector,
		Bulkhead isolation,
		CircuitBreaker breaker
	) {
	}
}
