package com.lucidx.common.resilience;

import java.time.Duration;

import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("lucidx.http")
public record HttpResilienceProperties(
	@DefaultValue("3000") int connectTimeoutMs,
	@DefaultValue("5000") int responseTimeoutMs,
	@DefaultValue("30000") int streamTimeoutMs,
	@DefaultValue("15000") int totalTimeoutMs,
	@DefaultValue("120000") int streamTotalTimeoutMs,
	@DefaultValue("600000") int aiStreamTotalTimeoutMs,
	@DefaultValue("500") int acquireTimeoutMs,
	@DefaultValue("64") int maxConnections,
	@DefaultValue("32") int maxPending,
	@DefaultValue("48") int maxConcurrent,
	@DefaultValue("40") int windowSize,
	@DefaultValue("20") int minimumCalls,
	@DefaultValue("50") int failureRate,
	@DefaultValue("15") int openSeconds
) {
	public HttpResilienceProperties {
		if (connectTimeoutMs < 1 || connectTimeoutMs > 60000 || acquireTimeoutMs < 1 || acquireTimeoutMs > 60000 ||
			responseTimeoutMs < 1 || responseTimeoutMs > 300000 || streamTimeoutMs < 1 || streamTimeoutMs > 600000 ||
			totalTimeoutMs < 1 || totalTimeoutMs > 600000 ||
			streamTotalTimeoutMs < 1 || streamTotalTimeoutMs > 3600000 || aiStreamTotalTimeoutMs < 1
				|| aiStreamTotalTimeoutMs > 3600000) {
			throw new IllegalArgumentException("出站 HTTP 超时无效");
		}
		if (maxConnections < 1 || maxConnections > 1024 || maxPending < 1 || maxPending > 2048 ||
			maxConcurrent < 1 || maxConcurrent > maxConnections + maxPending) {
			throw new IllegalArgumentException("出站 HTTP 连接或并发上限无效");
		}
		if (minimumCalls < 1 || minimumCalls > windowSize || windowSize > 10000 || failureRate < 1 ||
			failureRate > 100 || openSeconds < 1 || openSeconds > 3600) {
			throw new IllegalArgumentException("出站 HTTP 熔断配置无效");
		}
	}

	public Duration totalTimeout(Target target) {
		int millis = target == Target.GATEWAY ? this.streamTotalTimeoutMs
			: target == Target.AI_GATEWAY ? this.aiStreamTotalTimeoutMs : this.totalTimeoutMs;
		return Duration.ofMillis(millis);
	}

	public BulkheadConfig bulkhead() {
		return BulkheadConfig.custom()
			.maxConcurrentCalls(this.maxConcurrent)
			.maxWaitDuration(Duration.ZERO)
			.build();
	}

	public CircuitBreakerConfig circuitBreaker() {
		return CircuitBreakerConfig.custom()
			.slidingWindowSize(this.windowSize)
			.minimumNumberOfCalls(this.minimumCalls)
			.failureRateThreshold(this.failureRate)
			.waitDurationInOpenState(Duration.ofSeconds(this.openSeconds))
			.permittedNumberOfCallsInHalfOpenState(Math.min(this.maxConcurrent, 3))
			.build();
	}
}
