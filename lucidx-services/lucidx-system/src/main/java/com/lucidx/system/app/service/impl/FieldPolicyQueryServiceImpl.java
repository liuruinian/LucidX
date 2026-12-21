package com.lucidx.system.app.service.impl;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.BusinessResources;
import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.common.permission.FieldPolicyResolver;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.FieldPolicyQueryService;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.Resource;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.UserFields;

/**
 * 与 A2 共用有效角色、资源与权限池事实源；同一快照读取版本与字段授权，不缓存策略。
 */
@Service
public class FieldPolicyQueryServiceImpl implements FieldPolicyQueryService {
    private final TenantGateway tenants;

    private final TenantResourceGateway pools;

    private final UserGateway users;

    private final RoleGateway roles;

    private final ResourceGateway resources;

    private final List<FieldDefinition> definitions;

    public FieldPolicyQueryServiceImpl(
        TenantGateway tenants,
        TenantResourceGateway pools,
        UserGateway users,
        RoleGateway roles,
        ResourceGateway resources,
        List<BusinessResources> businessResources
    ) {
        this.tenants = tenants;
        this.pools = pools;
        this.users = users;
        this.roles = roles;
        this.resources = resources;
        this.definitions = BusinessResources.register(UserFields.DEFINITIONS, businessResources);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ,
        propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public FieldPolicySnapshot snapshot(long tenantId, long userId, long version, String operation) {
        FieldPolicySnapshot.deny(operation);
        if (tenantId <= 0 || userId <= 0 || version < 0) throw denied("字段权限主体无效");
        var tenant = tenants.findById(tenantId).orElseThrow(() -> denied("租户不存在"));
        if (!tenant.active() || tenant.expired(OffsetDateTime.now())) throw denied("租户停用或到期");
        if (tenant.getSessionVersion() != version) throw new ServiceException(ErrorCode.SESSION_VERSION_MISMATCH, "权限已变更，请重新登录");
        return TenantContextHolder.callWith(LxTenant.of(tenantId, tenant.getTenantCode(), IsolationMode.ROW, version), () -> {
            var user = users.findById(userId).orElseThrow(() -> denied("用户不存在或不属于当前租户"));
            if (!user.active()) throw denied("用户已停用");
            Set<Long> pool = tenant.platform() ? null : pools.findResourceIds(tenantId);
            List<Resource> eligible = resources.findAllNodes().stream().filter(Resource::active)
                .filter(res -> tenant.platform() || !res.platformOnly())
                .filter(res -> pool == null || pool.contains(res.getId())).toList();
            Set<Long> operationIds = eligible.stream().filter(res -> operation.equals(res.getPerms()))
                .map(Resource::getId).collect(Collectors.toSet());
            List<Set<String>> grants = roles.findByIds(users.findRoleIds(userId)).stream().filter(Role::active)
                .map(role -> roles.findResourceIds(role.getId()))
                .filter(ids -> ids.stream().anyMatch(operationIds::contains))
                .map(ids -> eligible.stream().filter(res -> ids.contains(res.getId())).map(Resource::getPerms)
                    .filter(java.util.Objects::nonNull).collect(Collectors.toSet())).toList();
            return FieldPolicyResolver.resolve(tenantId, userId, version, operation, definitions, grants);
        });
    }

    private ServiceException denied(String message) {
        return new ServiceException(ErrorCode.FORBIDDEN, message);
    }
}
