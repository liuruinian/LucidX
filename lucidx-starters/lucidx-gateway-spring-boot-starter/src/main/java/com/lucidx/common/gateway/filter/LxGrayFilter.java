package com.lucidx.common.gateway.filter;

import com.lucidx.common.gateway.property.LxGatewayProperties;
import com.lucidx.common.gateway.ratelimit.LxTenantKeyResolver;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 灰度标记：按租户映射或按租户哈希比例打标，写进下游请求头。
 *
 * <p>为什么在网关做：服务端做灰度需要先知道"这个请求属于哪一批"，而租户身份只有网关最早拿到。
 * 在网关统一打标，下游只需按头做路由/开关，不必各自解析用户。</p>
 *
 * <p>顺序必须在 {@link LxHeaderSanitizeFilter} 之后：先剥掉客户端伪造的同名头，
 * 再写入服务端判定的值，否则客户端能自己指定走哪套版本。</p>
 */
public class LxGrayFilter implements GlobalFilter, Ordered {

    public static final int ORDER = LxHeaderSanitizeFilter.ORDER + 10;

    private final LxGatewayProperties properties;

    public LxGrayFilter(LxGatewayProperties properties) {
        this.properties = properties;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        LxGatewayProperties.Gray gray = properties.getGray();
        if (!gray.isEnabled()) {
            return chain.filter(exchange);
        }
        String tenant = LxTenantKeyResolver.verifiedTenant(exchange);
        String tag = resolveTag(gray, tenant);
        if (tag == null) {
            return chain.filter(exchange);
        }
        ServerHttpRequest tagged = exchange.getRequest().mutate()
            .headers(headers -> headers.set(gray.getHeader(), tag))
            .build();
        return chain.filter(exchange.mutate().request(tagged).build());
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    /**
     * 计算灰度标记；返回 null 表示不打标（走正式版本）。
     *
     * <p>顺序：显式租户映射 &gt; 百分比（按租户哈希稳定分配，同一租户不会忽灰忽白）。</p>
     */
    String resolveTag(LxGatewayProperties.Gray gray, String tenant) {
        if (tenant == null || tenant.isBlank()) {
            return null;
        }
        String mapped = gray.getTenantTags().get(tenant.trim());
        if (mapped != null && !mapped.isBlank()) {
            return mapped;
        }
        int percentage = clamp(gray.getPercentage());
        if (percentage <= 0) {
            return null;
        }
        if (percentage >= 100) {
            return gray.getDefaultTag();
        }
        int bucket = Math.floorMod(tenant.trim().hashCode(), 100);
        return bucket < percentage ? gray.getDefaultTag() : null;
    }

    private int clamp(int percentage) {
        return Math.max(0, Math.min(100, percentage));
    }
}
