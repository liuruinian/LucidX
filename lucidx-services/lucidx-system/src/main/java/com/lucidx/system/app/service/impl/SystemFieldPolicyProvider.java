package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.permission.FieldPolicyProvider;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.FieldPolicyQueryService;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * 匿名、客户端凭证及平台全租户视图默认不获得字段权限；写入由 FieldGuard 明确拒绝。
 */
@Component
public class SystemFieldPolicyProvider implements FieldPolicyProvider {
    private final FieldPolicyQueryService queries;

    public SystemFieldPolicyProvider(FieldPolicyQueryService queries) {
        this.queries = queries;
    }

    @Override
    public FieldPolicySnapshot currentPolicy(String operation) {
        var tenant = TenantContextHolder.getOrNull();
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (tenant == null || tenant.platformWide() || tenant.actingBy() != null
            || !(authentication instanceof JwtAuthenticationToken jwt) || !jwt.isAuthenticated()) {
            return FieldPolicySnapshot.deny(operation);
        }
        var roles = jwt.getToken().getClaimAsStringList(LxConstants.CLAIM_ROLES);
        if (roles == null || roles.isEmpty()) return FieldPolicySnapshot.deny(operation);
        try {
            Object id = jwt.getToken().getClaims().get(LxConstants.CLAIM_TENANT_ID);
            Object version = jwt.getToken().getClaims().get(LxConstants.CLAIM_TSV);
            if (id == null || version == null || Long.parseLong(id.toString()) != tenant.tenantId()
                || Long.parseLong(version.toString()) != tenant.sessionVersion()) throw denied();
            // 查询另一个操作的 UI 可写状态时，未持有该操作只返回拒绝策略。
            if (jwt.getAuthorities().stream().noneMatch(auth -> operation.equals(auth.getAuthority()))) {
                return FieldPolicySnapshot.deny(operation);
            }
            return queries.snapshot(tenant.tenantId(), Long.parseLong(jwt.getToken().getSubject()), tenant.sessionVersion(), operation);
        } catch (NumberFormatException ex) {
            throw denied();
        }
    }

    private ServiceException denied() {
        return new ServiceException(ErrorCode.FORBIDDEN, "字段权限缺少可信主体或版本不匹配");
    }
}
