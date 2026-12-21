package com.lucidx.extension;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopePolicyProvider;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.TenantContextHolder;

/** 复用宿主基于已验证主体计算的快照。平台全局视图和代入身份均不得操作扩展。 */
public record ExtensionAccess(DataScopePolicyProvider policies) {
    public DataScopePolicy require(String permission) {
        var tenant = TenantContextHolder.require();
        if (tenant.platformWide() || tenant.actingBy() != null || tenant.isolation() != IsolationMode.ROW) {
            throw new ServiceException(ErrorCode.FORBIDDEN);
        }
        var policy = policies.currentPolicy(permission);
        if (policy == null || policy.denied() || !permission.equals(policy.permission())
            || !tenant.tenantId().equals(policy.tenantId()) || tenant.sessionVersion() != policy.sessionVersion()) {
            throw new ServiceException(ErrorCode.FORBIDDEN);
        }
        return policy;
    }

    public DataScopePolicy creator(String permission) {
        var policy = require(permission);
        if (!policy.permitsCreation()) {
            throw new ServiceException(ErrorCode.FORBIDDEN);
        }
        return policy;
    }
}
