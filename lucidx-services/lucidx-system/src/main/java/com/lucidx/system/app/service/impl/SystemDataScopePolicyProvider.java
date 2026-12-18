package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopePolicyProvider;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.DataScopeQueryService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * 复用资源服务器已验签 Authentication；拒绝客户端凭证、匿名与跨租户代入的用户冒用。
 */
@Component
public class SystemDataScopePolicyProvider implements DataScopePolicyProvider {
    private final DataScopeQueryService queries;

    public SystemDataScopePolicyProvider(DataScopeQueryService queries) {
        this.queries = queries;
    }

    @Override
    public DataScopePolicy currentPolicy(String permission) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        var tenant = TenantContextHolder.require();
        if (!(authentication instanceof JwtAuthenticationToken jwt) || !jwt.isAuthenticated()
            || tenant.platformWide() || tenant.actingBy() != null) throw denied();
        try {
            long userId = Long.parseLong(jwt.getToken().getSubject());
            Object claim = jwt.getToken().getClaims().get(LxConstants.CLAIM_TENANT_ID);
            Object version = jwt.getToken().getClaims().get(LxConstants.CLAIM_TSV);
            if (claim == null || version == null || Long.parseLong(claim.toString()) != tenant.tenantId()
                || Long.parseLong(version.toString()) != tenant.sessionVersion()
                || jwt.getAuthorities().stream().noneMatch(authority -> permission.equals(authority.getAuthority()))) {
                throw denied();
            }
            return queries.snapshot(tenant.tenantId(), userId, tenant.sessionVersion(), permission);
        } catch (NumberFormatException ex) {
            throw denied();
        }
    }

    private ServiceException denied() {
        return new ServiceException(ErrorCode.FORBIDDEN, "缺少可信用户主体或当前业务操作权限");
    }
}
