package com.lucidx.common.security.tenant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.lucidx.common.security.property.LxSecurityProperties;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("租户上下文过滤器")
class TenantContextFilterTest {
    private final TenantContextFilter filter = new TenantContextFilter(
        new ClaimBasedTenantResolver(new LxSecurityProperties()), new LxSecurityProperties());

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("在过滤器链内建立租户上下文，请求结束后清理")
    void shouldBuildAndClearTenantContext() throws Exception {
        authenticateWithJwt(Map.of(
            "tenant_id", 1L,
            "tenant_code", "tenant-a",
            "roles", List.of("USER")));

        AtomicReference<String> seenInChain = new AtomicReference<>();
        var request = new MockHttpServletRequest("GET", "/demo");

        filter.doFilter(request, new MockHttpServletResponse(), chainCapturing(seenInChain));

        assertThat(request.getAttribute("lucidx.verifiedTenantCode")).isEqualTo("tenant-a");

        assertThat(seenInChain.get()).isEqualTo("tenant-a");
        assertThat(TenantContextHolder.getOrNull())
            .as("线程池复用下残留租户上下文会导致串租户")
            .isNull();
    }

    @Test
    @DisplayName("非 JWT 认证（如匿名或表单登录）不建立租户上下文")
    void shouldIgnoreNonJwtAuthentication() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated("alice", null, List.of()));

        AtomicReference<String> seenInChain = new AtomicReference<>();
        filter.doFilter(new MockHttpServletRequest("GET", "/demo"), new MockHttpServletResponse(),
            chainCapturing(seenInChain));

        assertThat(seenInChain.get()).isNull();
    }

    @Test
    @DisplayName("顺序为 -90，必须晚于 springSecurityFilterChain（-100）")
    void shouldRunAfterSecurityFilterChain() {
        assertThat(filter.getOrder()).isEqualTo(-90);
        assertThat(TenantContextFilter.ORDER).isLessThan(-100 + 11);
        assertThat(filter.getOrder()).isGreaterThan(-100);
    }

    private void authenticateWithJwt(Map<String, Object> claims) {
        Jwt jwt = Jwt.withTokenValue("fake-token")
            .header("alg", "none")
            .subject("alice")
            .claims(existing -> existing.putAll(claims))
            .build();
        // 用三参构造器：只有它会把 token 标记为 authenticated
        SecurityContextHolder.getContext().setAuthentication(
            new JwtAuthenticationToken(jwt, List.of(), jwt.getSubject()));
    }

    private FilterChain chainCapturing(AtomicReference<String> holder) {
        return (request, response) -> {
            LxTenant tenant = TenantContextHolder.getOrNull();
            holder.set(tenant == null ? null : tenant.tenantCode());
        };
    }
}
