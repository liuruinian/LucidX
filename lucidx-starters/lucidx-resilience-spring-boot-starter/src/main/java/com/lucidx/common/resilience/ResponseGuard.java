package com.lucidx.common.resilience;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.ExchangeFunction;

/** 连接失败、超时和 5xx 计入熔断。调用端取消和业务拒绝不属于下游故障。 */
final class ResponseGuard implements ExchangeFilterFunction {

	private final Bulkhead isolation;

	private final CircuitBreaker breaker;

	private final Duration timeout;

	ResponseGuard(Bulkhead isolation, CircuitBreaker breaker, Duration timeout) {
		this.isolation = isolation;
		this.breaker = breaker;
		this.timeout = timeout;
	}

	@Override
	public Mono<ClientResponse> filter(ClientRequest request, ExchangeFunction next) {
		return Mono.defer(() -> {
			this.isolation.acquirePermission();
			try {
				this.breaker.acquirePermission();
			}
			catch (RuntimeException failure) {
				this.isolation.releasePermission();
				throw failure;
			}

			Call call = new Call();
			return Mono.defer(() -> next.exchange(request))
				.timeout(this.timeout)
				.switchIfEmpty(Mono.error(new IllegalStateException("HTTP 客户端未返回响应")))
				.map(call::observe)
				.doOnError(call::failed)
				.doOnCancel(call::cancelled);
		});
	}

	private final class Call {

		private final Scheduler timer = Schedulers.parallel();

		private final long started = this.timer.now(TimeUnit.NANOSECONDS);

		private final AtomicBoolean finished = new AtomicBoolean();

		private ClientResponse observe(ClientResponse response) {
			// 从连接池取连接、请求上传、响应头与正文共享一次预算。每个数据块不能重置截止时间。
			return response.mutate()
				.body(body -> Flux.defer(() -> withinDeadline(body))
					.doOnComplete(() -> completed(response.statusCode().is5xxServerError()))
					.doOnError(this::failed)
					.doOnCancel(this::cancelled))
				.build();
		}

		private Flux<DataBuffer> withinDeadline(Flux<DataBuffer> body) {
			long left = Math.max(0, ResponseGuard.this.timeout.toNanos() - elapsed());
			AtomicBoolean expired = new AtomicBoolean();
			Mono<Long> alarm = Mono.delay(Duration.ofNanos(left), this.timer)
				.doOnNext(tick -> expired.set(true));
			// 先由定时信号取消上游，再报告超时。直接让定时器抛错会遗留原订阅。
			return body.takeUntilOther(alarm)
				.concatWith(Mono.defer(() -> expired.get() ?
					Mono.error(new TimeoutException("下游响应超出总时限")) : Mono.empty()));
		}

		private long elapsed() {
			return this.timer.now(TimeUnit.NANOSECONDS) - this.started;
		}

		private void completed(boolean serverFailed) {
			if (serverFailed) {
				failed(new IllegalStateException("下游 HTTP 服务端错误"));
			}
			else {
				finish(() -> ResponseGuard.this.breaker.onSuccess(elapsed(), TimeUnit.NANOSECONDS));
			}
		}

		private void failed(Throwable failure) {
			finish(() -> ResponseGuard.this.breaker.onError(elapsed(), TimeUnit.NANOSECONDS, failure));
		}

		private void cancelled() {
			finish(ResponseGuard.this.breaker::releasePermission);
		}

		// WebClient 消费后可再次调用 releaseBody，取消和失败也可能并发到达。
		private void finish(Runnable record) {
			if (this.finished.compareAndSet(false, true)) {
				try {
					record.run();
				}
				finally {
					ResponseGuard.this.isolation.onComplete();
				}
			}
		}
	}
}
