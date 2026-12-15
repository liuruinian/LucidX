package com.lucidx.common.gateway.filter;

import com.lucidx.common.gateway.property.LxGatewayProperties;
import com.lucidx.common.gateway.ratelimit.LxTenantKeyResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("网关过滤器与限流 key")
class LxGatewayFilterTest {

    @Test
    @DisplayName("限流 key 取租户头；缺失时落到 anonymous")
    void keyResolverShouldUseTenant() {
        LxTenantKeyResolver resolver = new LxTenantKeyResolver(new LxGatewayProperties());

        String tenantKey = resolver.resolve(exchange(MockServerHttpRequest.get("/demo")
                .header("X-Tenant-ID", "tenant-a"))).block();
        String anonymousKey = resolver.resolve(exchange(MockServerHttpRequest.get("/demo"))).block();

        assertThat(tenantKey).isEqualTo("tenant-a");
        assertThat(anonymousKey).isEqualTo(LxTenantKeyResolver.ANONYMOUS_KEY);
    }

    @Test
    @DisplayName("净化过滤器剥离客户端伪造的 X-Lx-*，但保留租户头")
    void sanitizeShouldStripForgedInternalHeaders() {
        LxGatewayProperties properties = new LxGatewayProperties();
        ServerWebExchange seen = runChain(new LxHeaderSanitizeFilter(properties), null,
                MockServerHttpRequest.get("/demo")
                        .header("X-Lx-Gray", "v2")
                        .header("X-Lx-Trace-Id", "forged")
                        .header("X-Tenant-ID", "tenant-a")
                        .header("X-Normal", "keep"));

        HttpHeaders headers = seen.getRequest().getHeaders();
        assertThat(headers.containsKey("X-Lx-Gray")).isFalse();
        assertThat(headers.containsKey("X-Lx-Trace-Id")).isFalse();
        assertThat(headers.getFirst("X-Tenant-ID")).isEqualTo("tenant-a");
        assertThat(headers.getFirst("X-Normal")).isEqualTo("keep");
    }

    @Test
    @DisplayName("灰度：显式租户映射优先于百分比")
    void grayShouldPreferTenantMapping() {
        LxGatewayProperties properties = new LxGatewayProperties();
        properties.getGray().getTenantTags().put("tenant-a", "v2");
        properties.getGray().setPercentage(100);
        properties.getGray().setDefaultTag("v3");

        ServerWebExchange seen = runChain(null, new LxGrayFilter(properties),
                MockServerHttpRequest.get("/demo").header("X-Tenant-ID", "tenant-a"));

        assertThat(seen.getRequest().getHeaders().getFirst("X-Lx-Gray")).isEqualTo("v2");
    }

    @Test
    @DisplayName("灰度：0% 不打标，100% 全量打标")
    void grayPercentageBoundaries() {
        LxGatewayProperties properties = new LxGatewayProperties();

        ServerWebExchange none = runChain(null, new LxGrayFilter(properties),
                MockServerHttpRequest.get("/demo").header("X-Tenant-ID", "tenant-a"));
        assertThat(none.getRequest().getHeaders().containsKey("X-Lx-Gray")).isFalse();

        properties.getGray().setPercentage(100);
        ServerWebExchange all = runChain(null, new LxGrayFilter(properties),
                MockServerHttpRequest.get("/demo").header("X-Tenant-ID", "tenant-a"));
        assertThat(all.getRequest().getHeaders().getFirst("X-Lx-Gray")).isEqualTo("gray");
    }

    @Test
    @DisplayName("净化 + 灰度串联：客户端伪造的灰度标记被服务端值覆盖")
    void sanitizeThenGrayShouldOverrideForgedTag() {
        LxGatewayProperties properties = new LxGatewayProperties();
        properties.getGray().getTenantTags().put("tenant-a", "v2");

        ServerWebExchange seen = runChain(new LxHeaderSanitizeFilter(properties), new LxGrayFilter(properties),
                MockServerHttpRequest.get("/demo")
                        .header("X-Lx-Gray", "hacked-v9")
                        .header("X-Tenant-ID", "tenant-a"));

        assertThat(seen.getRequest().getHeaders().getFirst("X-Lx-Gray")).isEqualTo("v2");
    }

    private ServerWebExchange exchange(MockServerHttpRequest.BaseBuilder<?> requestBuilder) {
        return MockServerWebExchange.from(requestBuilder.build());
    }

    private ServerWebExchange runChain(LxHeaderSanitizeFilter sanitizeFilter, LxGrayFilter grayFilter,
                                       MockServerHttpRequest.BaseBuilder<?> requestBuilder) {
        ServerWebExchange exchange = exchange(requestBuilder);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();
        GatewayFilterChain terminal = current -> {
            captured.set(current);
            return Mono.empty();
        };
        GatewayFilterChain chain = terminal;
        if (grayFilter != null) {
            GatewayFilterChain downstream = chain;
            chain = current -> grayFilter.filter(current, downstream);
        }
        if (sanitizeFilter != null) {
            GatewayFilterChain downstream = chain;
            chain = current -> sanitizeFilter.filter(current, downstream);
        }
        chain.filter(exchange).block();
        return captured.get();
    }
}
