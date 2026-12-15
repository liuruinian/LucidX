package com.lucidx.system.app.service.impl;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.Resource;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.Tenant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 权限快照用例实现。
 *
 * <p>内部调用（auth 签发令牌）没有租户上下文，但用户、角色表都带 {@code tenant_id}；
 * 这里先查出租户，再用 {@link TenantContextHolder#callWith} 切到该租户上下文执行查询——
 * 既让拦截器照常过滤（不必给每条查询加 {@code @TenantIgnore}），也避免忘记过滤导致串租户。</p>
 */
@Service
@Transactional(readOnly = true)
public class PermissionQueryServiceImpl implements PermissionQueryService {

    private final TenantGateway tenantGateway;
    private final TenantResourceGateway tenantResourceGateway;
    private final UserGateway userGateway;
    private final RoleGateway roleGateway;
    private final com.lucidx.system.domain.gateway.ResourceGateway resourceGateway;

    public PermissionQueryServiceImpl(TenantGateway tenantGateway,
                                      TenantResourceGateway tenantResourceGateway,
                                      UserGateway userGateway,
                                      RoleGateway roleGateway,
                                      com.lucidx.system.domain.gateway.ResourceGateway resourceGateway) {
        this.tenantGateway = tenantGateway;
        this.tenantResourceGateway = tenantResourceGateway;
        this.userGateway = userGateway;
        this.roleGateway = roleGateway;
        this.resourceGateway = resourceGateway;
    }

    @Override
    public PermissionSnapshotDTO snapshot(long tenantId, long userId) {
        Tenant tenant = tenantGateway.findById(tenantId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId));
        LxTenant tenantContext = LxTenant.of(tenantId, tenant.getTenantCode(), IsolationMode.ROW,
                tenant.getSessionVersion());
        return TenantContextHolder.callWith(tenantContext, () -> compute(tenant, userId));
    }

    private PermissionSnapshotDTO compute(Tenant tenant, long userId) {
        // findById 被租户拦截器过滤：查不到说明这个用户不属于该租户
        userGateway.findById(userId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND,
                        "用户不存在或不属于该租户: " + userId));

        List<Long> roleIds = userGateway.findRoleIds(userId);
        List<Role> activeRoles = roleIds.isEmpty() ? List.of() : roleGateway.findByIds(roleIds).stream()
                .filter(Role::active)
                .toList();
        List<String> roleCodes = activeRoles.stream()
                .map(Role::getRoleCode)
                .sorted()
                .toList();

        Set<Long> authorized = roleGateway.findResourceIdsByRoleIds(
                activeRoles.stream().map(Role::getId).toList());
        // 平台租户是资源管理者，不受权限池限制；企业租户必须与池子求交集
        Set<Long> pool = tenant.platform() ? null : tenantResourceGateway.findResourceIds(tenant.getId());

        List<String> permissions = resourceGateway.findAllNodes().stream()
                .filter(Resource::active)
                .filter(resource -> authorized.contains(resource.getId()))
                .filter(resource -> pool == null || pool.contains(resource.getId()))
                .map(Resource::getPerms)
                .filter(Objects::nonNull)
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();

        return new PermissionSnapshotDTO(userId, tenant.getId(), tenant.getTenantCode(),
                roleCodes, permissions, tenant.getSessionVersion());
    }
}
