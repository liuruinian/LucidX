package com.lucidx.gateway.limit;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import com.lucidx.common.gateway.filter.LxGrayFilter;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

/**
 * WebFilter 完成鉴权，再按匹配的路由执行单实例并发保护、跨实例共享的身份令牌桶。
 */
@Component
final class RouteAdmissionFilter implements GlobalFilter, Ordered {
    private final KeyResolver resolver;
    private final RouteQuota quota;
    private final ConcurrentHashMap<String, Integer> active = new ConcurrentHashMap<>();

    RouteAdmissionFilter(@Qualifier("lxTenantKeyResolver") KeyResolver resolver, RouteQuota quota) {
        this.resolver = resolver;
        this.quota = quota;
    }

    private static int limit(Route route, String field) {
        try {
            int value = Integer.parseInt(String.valueOf(route.getMetadata().get(field)));
            return value > 0 && value <= 1_000_000 ? value : 0;
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    private static Mono<Void> reject(ServerWebExchange exchange, boolean unavailable) {
        var response = exchange.getResponse();
        response.setStatusCode(unavailable ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, "1");
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] content = (unavailable
            ? "{\"success\":false,\"code\":1005,\"msg\":\"限流服务暂不可用\"}"
            : "{\"success\":false,\"code\":429,\"msg\":\"请求过于频繁\"}").getBytes(StandardCharsets.UTF_8);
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
            return Mono.defer(() -> resolver.resolve(exchange))
                .filter(key -> !key.isBlank())
                .flatMap(key -> quota.acquire(id, key, rate, burst))
                .timeout(Duration.ofSeconds(2))
                .map(allowed -> allowed ? Decision.ALLOW : Decision.LIMIT)
                .defaultIfEmpty(Decision.ERROR)
                .onErrorReturn(Decision.ERROR)
                .flatMap(decision -> decision == Decision.ALLOW
                    ? chain.filter(exchange) : reject(exchange, decision == Decision.ERROR))
                .doFinally(signal -> active.computeIfPresent(id, (ignored, count) -> count == 1 ? null : count - 1));
        });
    }

    private boolean enter(String id, int max) {
        var acquired = new AtomicBoolean();
        active.compute(id, (key, value) -> {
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
