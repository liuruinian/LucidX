package com.lucidx.common.security.tenant;
import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.security.property.LxSecurityProperties;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;

/**
 * 租户上下文过滤器：从<b>已验签</b>的 {@link Authentication} 构建 {@link LxTenant}。
 *
 * <p>顺序 -90：springSecurityFilterChain 是 -100，必须排在它之后。相对 scoc-service 的改进——
 * 那边这个 filter 排在 Security 之前并自行解析 JWT，等于同一份密钥用两次、还可能给未认证请求
 * 建出上下文；这里复用 {@code Authentication}，少一次解析，也不可能为匿名请求建立租户。</p>
 *
 * <p>结束时必须清理 ThreadLocal 与 MDC，否则线程池复用会把租户身份带给下一个请求。</p>
 */
public class TenantContextFilter extends OncePerRequestFilter implements Ordered {
    /**
     * 设计 2.2 的过滤器顺序
     */
    public static final int ORDER = -90;

    private final LxTenantResolver tenantResolver;

    private final LxSecurityProperties properties;

    public TenantContextFilter(LxTenantResolver tenantResolver, LxSecurityProperties properties) {
        this.tenantResolver = tenantResolver;
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication instanceof JwtAuthenticationToken jwtAuthentication && authentication.isAuthenticated()) {
                LxTenant tenant = tenantResolver.resolve(jwtAuthentication, request.getHeader(properties.getTenantHeader()));
                if (tenant != null) {
                    TenantContextHolder.set(tenant);
                    if (TraceContext.isSafe(tenant.tenantCode())) {
                        request.setAttribute(TraceContext.VERIFIED_TENANT_ATTRIBUTE, tenant.tenantCode());
                        MDC.put(LxConstants.MDC_TENANT_CODE, tenant.tenantCode());
                    }
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(LxConstants.MDC_TENANT_CODE);
            TenantContextHolder.clear();
        }
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
