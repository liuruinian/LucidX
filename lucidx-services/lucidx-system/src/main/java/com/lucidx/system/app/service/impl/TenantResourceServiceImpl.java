package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.app.service.TenantResourceService;
import com.lucidx.system.app.service.support.TenantPoolChange;
import com.lucidx.system.app.service.support.TenantPoolSynchronizer;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.domain.model.entity.Resource;
import com.lucidx.system.domain.model.entity.ResourceRef;
import com.lucidx.system.domain.model.entity.Tenant;
import com.lucidx.system.domain.service.ResourceTreeExpander;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 企业权限池用例实现。
 *
 * <p>手工授权只替换 MANUAL 来源行，PACKAGE 行由产品包绑定/同步维护；
 * 有效权限池为两者并集，池缩容后同步清理超权角色授权。</p>
 */
@Service
public class TenantResourceServiceImpl implements TenantResourceService {

    private final TenantGateway tenantGateway;
    private final TenantResourceGateway tenantResourceGateway;
    private final ResourceGateway resourceGateway;
    private final TenantPoolSynchronizer tenantPoolSynchronizer;

    public TenantResourceServiceImpl(TenantGateway tenantGateway,
                                     TenantResourceGateway tenantResourceGateway,
                                     ResourceGateway resourceGateway,
                                     TenantPoolSynchronizer tenantPoolSynchronizer) {
        this.tenantGateway = tenantGateway;
        this.tenantResourceGateway = tenantResourceGateway;
        this.resourceGateway = resourceGateway;
        this.tenantPoolSynchronizer = tenantPoolSynchronizer;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> poolResourceIds(long tenantId) {
        requireTenant(tenantId);
        return tenantResourceGateway.findResourceIds(tenantId);
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation="system:tenant:grant-resources", targetType="TENANT", tenantFromTarget=true, countResult=true)
    public int grant(long tenantId, List<Long> selectedIds) {
        Tenant tenant = requireTenant(tenantId);
        List<Resource> nodes = resourceGateway.findAllNodes();
        List<ResourceRef> refs = nodes.stream()
                .map(node -> new ResourceRef(node.getId(), node.getParentId(), node.getResourceType(),
                        node.getStatus()))
                .toList();
        Set<Long> expanded = ResourceTreeExpander.expand(refs, selectedIds);

        if (!tenant.platform()) {
            // 企业租户不能拿到平台专属资源：展开闭包里只要出现 P 就整体拒绝，不静默裁掉
            Map<Long, Resource> byId = nodes.stream()
                    .collect(Collectors.toMap(Resource::getId, Function.identity(), (a, b) -> a));
            boolean containsPlatformOnly = expanded.stream()
                    .map(byId::get)
                    .anyMatch(resource -> resource != null && resource.platformOnly());
            if (containsPlatformOnly) {
                throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                        "平台专属资源不能授给企业租户");
            }
        }
        TenantPoolChange change = tenantPoolSynchronizer.applyManualChange(tenantId, expanded);
        return change.effectivePool().size();
    }

    private Tenant requireTenant(long tenantId) {
        return tenantGateway.findById(tenantId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId));
    }
}
