package com.lucidx.bff.auth;

import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpCookie;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import java.net.InetSocketAddress;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("BFF 请求与 CSRF 校验")
class BffRequestServiceTest {

    private final LxBffProperties properties = new LxBffProperties();
    private final BffRequestService service = new BffRequestService(properties);

    @Test
    void shouldAcceptMatchingCsrfToken() {
        properties.setAllowedOrigins(List.of("http://localhost:3001"));
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/bff/auth/login")
            .header("X-CSRF-Token", "csrf")
            .header("Origin", "http://localhost:3001")
            .cookie(new HttpCookie("lx_csrf", "csrf")));
        service.requireCsrf(exchange, "csrf");
        assertThat(service.crossSite(exchange)).isFalse();
    }

    @Test
    void shouldRejectCrossSiteAndWrongCsrf() {
        properties.setAllowedOrigins(List.of("http://localhost:3001"));
        MockServerWebExchange crossSite = MockServerWebExchange.from(MockServerHttpRequest.post("/bff/auth/login")
            .header("Origin", "https://evil.example"));
        assertThat(service.crossSite(crossSite)).isTrue();
        assertThatThrownBy(() -> service.requireCsrf(crossSite, "csrf"))
            .isInstanceOf(BffException.class)
            .hasMessageContaining("CSRF");
    }

    @Test
    void shouldTrustForwardedForOnlyFromConfiguredProxies() {
        properties.setTrustedProxies(List.of("127.0.0.1"));
        MockServerWebExchange trusted = MockServerWebExchange.from(MockServerHttpRequest.get("/bff/auth/login")
            .remoteAddress(new InetSocketAddress("127.0.0.1", 1234))
            .header("X-Forwarded-For", "203.0.113.7, 198.51.100.16"));
        MockServerWebExchange untrusted = MockServerWebExchange.from(MockServerHttpRequest.get("/bff/auth/login")
            .remoteAddress(new InetSocketAddress("192.0.2.10", 1234))
            .header("X-Forwarded-For", "203.0.113.7"));

        assertThat(service.clientIp(trusted)).isEqualTo("198.51.100.16");
        properties.setTrustedProxies(List.of("127.0.0.1", "198.51.100.16"));
        assertThat(service.clientIp(trusted)).isEqualTo("203.0.113.7");
        assertThat(service.clientIp(untrusted)).isEqualTo("192.0.2.10");
    }

    @Test
    void shouldNormalizeTenantCodeAndMaskUsername() {
        assertThat(service.normalizeTenantCode("  Platform  ")).isEqualTo("platform");
        assertThat(service.maskUsername("admin")).isEqualTo("a***n");
        assertThat(service.maskUsername("ab")).isEqualTo("a***");
    }
}
