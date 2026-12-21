package com.lucidx.system.app.service.support;
import org.springframework.stereotype.Component;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopePolicyProvider;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.TenantContextHolder;

/**
 * 对文件、开通和消息等非通用 CRUD 操作，在应用层重新检查当前用户的有效操作授权。
 */
@Component
public class SaasAccess {
    private final DataScopePolicyProvider policies;

    public SaasAccess(DataScopePolicyProvider policies) {
        this.policies = policies;
    }

    public DataScopePolicy require(String operation) {
        var tenant = TenantContextHolder.require();
        if (tenant.isolation() != IsolationMode.ROW || tenant.actingBy() != null || tenant.platformWide()) {
            throw new ServiceException(ErrorCode.FORBIDDEN);
        }
        var policy = policies.currentPolicy(operation);
        if (policy == null || policy.denied() || !operation.equals(policy.permission())
            || !tenant.tenantId().equals(policy.tenantId()) || tenant.sessionVersion() != policy.sessionVersion()) {
            throw new ServiceException(ErrorCode.FORBIDDEN);
        }
        return policy;
    }
}
