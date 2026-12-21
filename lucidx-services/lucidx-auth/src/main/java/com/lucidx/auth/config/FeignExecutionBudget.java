package com.lucidx.auth.config;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.resilience.HttpResilienceProperties;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import org.slf4j.MDC;

import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;

/** 各契约共享线程总预算，方法级熔断和信号量由 Spring Cloud 装配。 */
final class FeignExecutionBudget implements Customizer<Resilience4JCircuitBreakerFactory>, AutoCloseable {
	private final HttpResilienceProperties limits;

	private final ThreadPoolExecutor workers;

	FeignExecutionBudget(HttpResilienceProperties limits) {
		this.limits = limits;
		this.workers = new CallPool(limits.maxConcurrent());
	}

	@Override
	public void customize(Resilience4JCircuitBreakerFactory factory) {
		factory.configureExecutorService(this.workers);
		factory.configureGroupExecutorService(group -> this.workers);
		TimeLimiterConfig deadline = TimeLimiterConfig.custom()
			.timeoutDuration(Duration.ofMillis(this.limits.responseTimeoutMs()))
			.cancelRunningFuture(true)
			.build();
		factory.configureDefault(id -> new Resilience4JConfigBuilder(id)
			.circuitBreakerConfig(this.limits.circuitBreaker())
			.timeLimiterConfig(deadline)
			.build());
	}

	@Override
	public void close() {
		this.workers.shutdownNow();
	}

	private static final class CallPool extends ThreadPoolExecutor {
		private CallPool(int maximum) {
			super(0, maximum, 30, TimeUnit.SECONDS, new SynchronousQueue<>(),
				Thread.ofPlatform().name("lx-feign-", 1).daemon().factory(), new AbortPolicy());
		}

		@Override
		public void execute(Runnable task) {
			Map<String, String> context = MDC.getCopyOfContextMap();
			super.execute(TraceContext.wrap(() -> {
				try {
					if (context != null) {
						MDC.setContextMap(context);
					}
					task.run();
				}
				finally {
					MDC.clear();
				}
			}));
		}
	}
}
