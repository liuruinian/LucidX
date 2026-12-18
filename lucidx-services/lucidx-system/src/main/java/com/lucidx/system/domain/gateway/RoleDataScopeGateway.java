package com.lucidx.system.domain.gateway;

import com.lucidx.system.domain.model.entity.RoleDataScope;

/**
 * 所有操作先验证角色归属；关系表自身也执行 tenant_id 过滤。
 */
public interface RoleDataScopeGateway {
    void lockRole(long roleId);

    RoleDataScope find(long roleId);

    void replace(long roleId, RoleDataScope scope);
}
