package com.lucidx.common.gateway.ratelimit;

import com.lucidx.common.gateway.property.LxGatewayProperties;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 按租户限流：同一租户共用配额，不同租户互不影响。
 *
 * <p>用租户而不是 IP 做 key：一个企业几千人可能挂在同一个出口 IP 上，
 * 按 IP 限流等于把整个企业当成一个用户；反过来，按用户限流又挡不住"一个租户开一堆账号刷接口"。</p>
 *
 * <p>租户来自请求头（{@code X-Tenant-ID}）；没有时统一落到 {@code anonymous} 桶，
 * 至少能挡住未知来源的洪水。</p>
 */
public class LxTenantKeyResolver implements KeyResolver {

    /**
     * 无租户信息时使用的桶名
     */
    public static final String ANONYMOUS_KEY = "anonymous";

    private final LxGatewayProperties properties;

    public LxTenantKeyResolver(LxGatewayProperties properties) {
        this.properties = properties;
    }

    @Override
    public Mono<String> resolve(ServerWebExchange exchange) {
        String tenant = exchange.getRequest().getHeaders().getFirst(properties.getTenantHeader());
        return Mono.just(tenant == null || tenant.isBlank() ? ANONYMOUS_KEY : tenant.trim());
    }
}
