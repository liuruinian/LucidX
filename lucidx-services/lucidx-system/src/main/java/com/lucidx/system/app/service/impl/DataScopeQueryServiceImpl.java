package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.DataScopeQueryService;
import com.lucidx.system.domain.ability.DataScopeResolver;
import com.lucidx.system.domain.gateway.*;
import com.lucidx.system.domain.model.entity.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 操作级快照与版本在同一数据库快照读取，不缓存权限结果，避免目录/策略变更后继续使用旧范围。
 */
@Service
public class DataScopeQueryServiceImpl implements DataScopeQueryService {
    private final TenantGateway tenants;
    private final TenantResourceGateway pools;
    private final UserGateway users;
    private final RoleGateway roles;
    private final ResourceGateway resources;
    private final RoleDataScopeGateway custom;
    private final OrganizationGateway organizations;
    private final DepartmentGateway departments;
    private final UserMembershipGateway memberships;

    public DataScopeQueryServiceImpl(TenantGateway tenants, TenantResourceGateway pools, UserGateway users,
                                     RoleGateway roles, ResourceGateway resources, RoleDataScopeGateway custom,
                                     OrganizationGateway organizations, DepartmentGateway departments,
                                     UserMembershipGateway memberships) {
        this.tenants = tenants;
        this.pools = pools;
        this.users = users;
        this.roles = roles;
        this.resources = resources;
        this.custom = custom;
        this.organizations = organizations;
        this.departments = departments;
        this.memberships = memberships;
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DataScopePolicy snapshot(long tenantId, long userId, long sessionVersion, String permission) {
        // 提前验证不可信的内部契约参数，避免非法主键或操作进入策略计算。
        DataScopePolicy.deny(tenantId, userId, sessionVersion, permission);
        Tenant tenant = tenants.findById(tenantId).orElseThrow(() -> denied("租户不存在"));
        if (!tenant.active() || tenant.expired(OffsetDateTime.now())) throw denied("租户停用或到期");
        if (tenant.getSessionVersion() != sessionVersion) {
            throw new ServiceException(ErrorCode.SESSION_VERSION_MISMATCH, "权限已变更，请重新登录");
        }
        var context = LxTenant.of(tenantId, tenant.getTenantCode(), IsolationMode.ROW, sessionVersion);
        return TenantContextHolder.callWith(context, () -> compute(tenant, userId, permission));
    }

    private DataScopePolicy compute(Tenant tenant, long userId, String permission) {
        var user = users.findById(userId).orElseThrow(() -> denied("用户不存在或不属于当前租户"));
        if (!user.active()) throw denied("用户已停用");
        Set<Long> pool = tenant.platform() ? null : pools.findResourceIds(tenant.getId());
        Set<Long> operationResources = resources.findAllNodes().stream().filter(Resource::active)
            .filter(resource -> tenant.platform() || !resource.platformOnly())
            .filter(resource -> permission.equals(resource.getPerms()))
            .filter(resource -> pool == null || pool.contains(resource.getId()))
            .map(Resource::getId).collect(Collectors.toSet());
        var operationRoles = roles.findByIds(users.findRoleIds(userId)).stream().filter(Role::active)
            .filter(role -> roles.findResourceIds(role.getId()).stream().anyMatch(operationResources::contains)).toList();
        var customScopes = new HashMap<Long, RoleDataScope>();
        operationRoles.stream().filter(role -> "CUSTOM".equals(role.getDataScope()))
            .forEach(role -> customScopes.put(role.getId(), custom.find(role.getId())));
        Set<Long> activeOrganizations = organizations.listAll().stream().filter(Organization::active)
            .map(Organization::id).collect(Collectors.toSet());
        return DataScopeResolver.resolve(tenant.getId(), userId, tenant.getSessionVersion(), permission,
            operationRoles, memberships.find(userId).primaryDepartmentId(), departments.listAll(),
            activeOrganizations, customScopes);
    }

    private ServiceException denied(String message) {
        return new ServiceException(ErrorCode.FORBIDDEN, message);
    }
}
