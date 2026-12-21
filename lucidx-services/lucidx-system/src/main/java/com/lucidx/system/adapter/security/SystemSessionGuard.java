package com.lucidx.system.adapter.security;
import java.time.OffsetDateTime;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.TenantQueryService;

/**
 * 每次进入管理端业务前读取租户表。避免令牌在权限回收后仍能操作未声明数据权限的接口。
 */
@Component
public final class SystemSessionGuard implements WebMvcConfigurer, HandlerInterceptor {
    private final TenantQueryService tenants;

    public SystemSessionGuard(TenantQueryService tenants) {
        this.tenants = tenants;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/system/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        var context = TenantContextHolder.getOrNull();
        if (context == null) {
            throw new ServiceException(ErrorCode.TENANT_REQUIRED, "缺少租户上下文");
        }
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwt) || !jwt.isAuthenticated()) {
            throw new ServiceException(ErrorCode.UNAUTHORIZED, "需要用户令牌");
        }
        var token = jwt.getToken();
        if (!context.tenantId().toString().equals(token.getClaimAsString(LxConstants.CLAIM_TENANT_ID))
            || !context.tenantCode().equals(token.getClaimAsString(LxConstants.CLAIM_TENANT_CODE))
            || context.isolation() != IsolationMode.ROW
            || !"ROW".equals(token.getClaimAsString(LxConstants.CLAIM_ISOLATION))) {
            throw new ServiceException(ErrorCode.FORBIDDEN, "租户身份不一致");
        }
        var current = tenants.snapshotById(context.tenantId());
        if (!current.usable(OffsetDateTime.now())) {
            throw new ServiceException(ErrorCode.TENANT_DISABLED, "租户已停用或已到期");
        }
        if (!context.tenantId().equals(current.tenantId()) || !context.tenantCode().equals(current.tenantCode())
            || !"ROW".equals(current.isolationMode()) || context.platformWide() && !current.platform()) {
            throw new ServiceException(ErrorCode.FORBIDDEN, "租户范围不一致");
        }
        if (!Long.toString(context.sessionVersion()).equals(token.getClaimAsString(LxConstants.CLAIM_TSV))
            || current.sessionVersion() == null || current.sessionVersion() != context.sessionVersion()) {
            throw new ServiceException(ErrorCode.SESSION_VERSION_MISMATCH, "权限已变更，请重新登录");
        }
        return true;
    }
}
