package com.lucidx.common.gateway.filter;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import com.lucidx.common.gateway.property.LxGatewayProperties;
import com.lucidx.common.gateway.ratelimit.LxTenantKeyResolver;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("网关过滤器与限流 key")
class LxGatewayFilterTest {
    @Test
    void sanitizerRebuildsTraceHeaderFromServerAttributeOnly() {
        var target = exchange(MockServerHttpRequest.get("/demo")
            .header("X-Lx-Trace-Id", "forged")
            .header("X-Lx-Internal-Token", "forged"));
        String verified = "4bf92f3577b34da6a3ce929d0e0e4736";
        target.getAttributes().put("lucidx.traceId", verified);
        var filter = new LxHeaderSanitizeFilter(new LxGatewayProperties());

        filter.filter(target, outgoing -> {
            var headers = outgoing.getRequest().getHeaders();

            assertThat(headers.get("X-Lx-Trace-Id")).containsExactly(verified);
            assertThat(headers.get("X-Lx-Internal-Token")).isNull();
            return Mono.empty();
        }).block();
    }

    @Test
    @DisplayName("限流桶只取已验签身份，伪造的租户头不能改变限流桶")
    void keyResolverShouldUseTenant() {
        LxTenantKeyResolver resolver = new LxTenantKeyResolver(new LxGatewayProperties());

        String tenantKey = resolver.resolve(exchange(MockServerHttpRequest.get("/demo")
            .header("X-Tenant-ID", "tenant-a"))).block();
        String anonymousKey = resolver.resolve(exchange(MockServerHttpRequest.get("/demo"))).block();

        assertThat(tenantKey).isEqualTo(anonymousKey);
        var verified = exchange(MockServerHttpRequest.get("/demo").header("X-Tenant-ID", "tenant-b"));
        LxTenantKeyResolver.authenticated(verified, "123", "45");
        assertThat(resolver.resolve(verified).block()).isEqualTo("tenant:123:user:45");
        assertThat(anonymousKey).isEqualTo(LxTenantKeyResolver.ANONYMOUS_KEY);
    }

    @Test
    void onlyTrustedProxyCanSupplyTheRightmostUntrustedClient() {
        var props = new LxGatewayProperties();
        var resolver = new LxTenantKeyResolver(props);
        var request = MockServerHttpRequest.get("/login")
            .remoteAddress(new java.net.InetSocketAddress("192.0.2.2", 80))
            .header("X-Forwarded-For", "198.51.100.7, 192.0.2.4, 192.0.2.3");
        assertThat(resolver.resolve(exchange(request)).block()).isEqualTo("ip:192.0.2.2");
        props.setTrustedProxies(java.util.List.of("192.0.2.2", "192.0.2.3"));
        assertThat(resolver.resolve(exchange(request)).block()).isEqualTo("ip:192.0.2.4");
        var invalid = MockServerHttpRequest.get("/login")
            .remoteAddress(new java.net.InetSocketAddress("192.0.2.2", 80))
            .header("X-Forwarded-For", "198.51.100.1, invalid.example");
        assertThat(resolver.resolve(exchange(invalid)).block()).isEqualTo("ip:192.0.2.2");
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
        assertThat(headers.containsHeader("X-Lx-Gray")).isFalse();
        assertThat(headers.containsHeader("X-Lx-Trace-Id")).isFalse();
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
            MockServerHttpRequest.get("/demo").header("X-Tenant-ID", "forged"));

        assertThat(seen.getRequest().getHeaders().getFirst("X-Lx-Gray")).isEqualTo("v2");
    }

    @Test
    @DisplayName("灰度：0% 不打标，100% 全量打标")
    void grayPercentageBoundaries() {
        LxGatewayProperties properties = new LxGatewayProperties();

        ServerWebExchange none = runChain(null, new LxGrayFilter(properties),
            MockServerHttpRequest.get("/demo").header("X-Tenant-ID", "forged"));
        assertThat(none.getRequest().getHeaders().containsHeader("X-Lx-Gray")).isFalse();

        properties.getGray().setPercentage(100);
        ServerWebExchange all = runChain(null, new LxGrayFilter(properties),
            MockServerHttpRequest.get("/demo").header("X-Tenant-ID", "forged"));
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
        if (grayFilter != null) {
            LxTenantKeyResolver.authenticated(exchange, "tenant-a", "1");
        }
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

