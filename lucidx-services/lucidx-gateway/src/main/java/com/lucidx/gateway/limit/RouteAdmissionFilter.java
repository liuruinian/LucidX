package com.lucidx.gateway.limit;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;

import com.lucidx.common.gateway.filter.LxGrayFilter;
import com.lucidx.common.resilience.HttpResilienceProperties;
import com.lucidx.common.resilience.Target;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import reactor.core.publisher.Mono;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

/**
 * WebFilter 完成鉴权，再按匹配的路由执行单实例并发保护、跨实例共享的身份令牌桶。
 */
@Component
final class RouteAdmissionFilter implements GlobalFilter, Ordered, MeterBinder {
	private final KeyResolver resolver;

	private final RouteQuota quota;

	private final Duration timeout;

	private final LongAdder timeouts = new LongAdder();

	private final LongAdder allowed = new LongAdder();

	private final LongAdder refused = new LongAdder();

	private final LongAdder errors = new LongAdder();

	private final ConcurrentMap<String, Integer> active = new ConcurrentHashMap<>();

	RouteAdmissionFilter(@Qualifier("lxTenantKeyResolver") KeyResolver resolver,
			RouteQuota quota, HttpResilienceProperties limits) {
		this.timeout = limits.totalTimeout(Target.GATEWAY);
		this.resolver = resolver;
		this.quota = quota;
	}

	private static int limit(Route route, String field) {
		try {
			int value = Integer.parseInt(String.valueOf(route.getMetadata().get(field)));
			return value > 0 && value <= 1_000_000 ? value : 0;
		}
		catch (NumberFormatException error) {
			return 0;
		}
	}

	private static Duration timeout(Route route, Duration fallback) {
		int value = limit(route, "lx-timeout-ms");
		return value == 0 ? fallback : Duration.ofMillis(value);
	}

	@Override
	public void bindTo(MeterRegistry registry) {
		Map<String, LongAdder> decisions = Map.of("accepted", this.allowed, "limited", this.refused,
			"unavailable", this.errors, "timeout", this.timeouts);
		decisions.forEach((result, count) -> FunctionCounter.builder("lucidx.gateway.admission", count, LongAdder::sum)
			.tag("result", result)
			.register(registry));
		registry.gauge("lucidx.gateway.active", this.active,
			counts -> counts.values().stream().mapToInt(Integer::intValue).sum());
	}

	private Mono<Void> reject(ServerWebExchange exchange, boolean unavailable) {
		if (unavailable) {
			this.errors.increment();
		}
		else {
			this.refused.increment();
		}
		ServerHttpResponse response = exchange.getResponse();
		response.setStatusCode(unavailable ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.TOO_MANY_REQUESTS);
		response.getHeaders().set(HttpHeaders.RETRY_AFTER, "1");
		response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
		byte[] content = (unavailable ?
			"{\"success\":false,\"code\":1005,\"msg\":\"限流服务暂不可用\"}" :
			"{\"success\":false,\"code\":429,\"msg\":\"请求过于频繁\"}").getBytes(StandardCharsets.UTF_8);
		return response.writeWith(Mono.just(response.bufferFactory().wrap(content)));
	}

	@Override
	public int getOrder() {
		return LxGrayFilter.ORDER + 10;
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
		Route route = exchange.getAttribute(GATEWAY_ROUTE_ATTR);
		if (route == null) {
			return reject(exchange, true);
		}
		int rate = limit(route, "lx-rate");
		int burst = limit(route, "lx-burst");
		int concurrent = limit(route, "lx-concurrency");
		if (rate == 0 || burst == 0 || concurrent == 0) {
			return reject(exchange, true);
		}
		String id = route.getId();
		return Mono.defer(() -> {
			if (!enter(id, concurrent)) {
				return reject(exchange, false);
			}
			return Mono.defer(() -> this.resolver.resolve(exchange))
				.filter(key -> !key.isBlank())
				.flatMap(key -> this.quota.acquire(id, key, rate, burst))
				.timeout(Duration.ofSeconds(2))
				.map(allowed -> allowed ? Decision.ALLOW : Decision.LIMIT)
				.defaultIfEmpty(Decision.ERROR)
				.onErrorReturn(Decision.ERROR)
				.flatMap(decision -> {
					if (decision != Decision.ALLOW) {
						return reject(exchange, decision == Decision.ERROR);
					}
					this.allowed.increment();
					return chain.filter(exchange)
						.timeout(timeout(route, this.timeout), Mono.defer(() -> deadline(exchange)));
				})
				.doFinally(signal -> this.active.computeIfPresent(id,
					(ignored, count) -> count == 1 ? null : count - 1));
		});
	}

	private Mono<Void> deadline(ServerWebExchange exchange) {
		this.timeouts.increment();
		ServerHttpResponse response = exchange.getResponse();
		if (response.isCommitted() || !response.setStatusCode(HttpStatus.GATEWAY_TIMEOUT)) {
			return Mono.error(new TimeoutException("网关转发超出总时限"));
		}
		HttpHeaders headers = response.getHeaders();
		headers.remove(HttpHeaders.CONTENT_ENCODING);
		headers.remove(HttpHeaders.CONTENT_DISPOSITION);
		headers.remove(HttpHeaders.TRANSFER_ENCODING);
		headers.remove(HttpHeaders.CONTENT_RANGE);
		headers.setContentLength(0);
		headers.setCacheControl("no-store");
		return response.setComplete();
	}

	private boolean enter(String id, int max) {
		AtomicBoolean acquired = new AtomicBoolean();
		this.active.compute(id, (key, value) -> {
			int count = value == null ? 0 : value;
			if (count >= max) {
				return count;
			}
			acquired.set(true);
			return count + 1;
		});
		return acquired.get();
	}

	private enum Decision {ALLOW, LIMIT, ERROR}
}
