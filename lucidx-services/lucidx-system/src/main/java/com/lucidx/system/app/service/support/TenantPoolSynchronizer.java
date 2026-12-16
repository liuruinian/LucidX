package com.lucidx.system.app.service.support;

import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.domain.model.entity.RoleResourceCleanup;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * 租户权限池同步与角色超权清理。
 *
 * <p>大厂 SaaS 套餐治理口径：</p>
 * <ul>
 *   <li>有效权限池 = PACKAGE ∪ MANUAL，两类来源分开替换，互不覆盖；</li>
 *   <li>权限池缩容后同步清理超出池子的角色授权，避免角色快照继续保留越权；</li>
 *   <li>只有权限池或角色授权实际变化时才递增租户会话版本，幂等提交不踢下线。</li>
 * </ul>
 */
@Component
public class TenantPoolSynchronizer {

    private final TenantResourceGateway tenantResourceGateway;
    private final RoleGateway roleGateway;
    private final TenantGateway tenantGateway;

    public TenantPoolSynchronizer(TenantResourceGateway tenantResourceGateway,
                                  RoleGateway roleGateway,
                                  TenantGateway tenantGateway) {
        this.tenantResourceGateway = tenantResourceGateway;
        this.roleGateway = roleGateway;
        this.tenantGateway = tenantGateway;
    }

    public TenantPoolChange previewPackageChange(long tenantId, Collection<Long> newPackageResources) {
        Set<Long> currentPool = tenantResourceGateway.findResourceIds(tenantId);
        Set<Long> manual = tenantResourceGateway.findManualResourceIds(tenantId);
        Set<Long> nextPool = union(manual, newPackageResources);
        return buildChange(tenantId, currentPool, nextPool);
    }

    public TenantPoolChange previewManualChange(long tenantId, Collection<Long> newManualResources) {
        Set<Long> currentPool = tenantResourceGateway.findResourceIds(tenantId);
        Set<Long> packageResources = tenantResourceGateway.findPackageResourceIds(tenantId);
        Set<Long> nextPool = union(packageResources, newManualResources);
        return buildChange(tenantId, currentPool, nextPool);
    }

    public TenantPoolChange applyPackageChange(long tenantId, Collection<Long> newPackageResources) {
        TenantPoolChange preview = previewPackageChange(tenantId, newPackageResources);
        tenantResourceGateway.replacePackage(tenantId, newPackageResources);
        return applyCleanupAndVersion(tenantId, preview);
    }

    public TenantPoolChange applyManualChange(long tenantId, Collection<Long> newManualResources) {
        TenantPoolChange preview = previewManualChange(tenantId, newManualResources);
        tenantResourceGateway.replaceManual(tenantId, newManualResources);
        return applyCleanupAndVersion(tenantId, preview);
    }

    private TenantPoolChange applyCleanupAndVersion(long tenantId, TenantPoolChange preview) {
        if (preview.cleanup().changed()) {
            roleGateway.removeResourcesOutsidePool(tenantId, preview.effectivePool());
        }
        if (preview.sessionInvalidated()) {
            tenantGateway.bumpSessionVersion(tenantId);
        }
        return preview;
    }

    private TenantPoolChange buildChange(long tenantId, Set<Long> currentPool, Set<Long> nextPool) {
        Set<Long> added = new TreeSet<>(nextPool);
        added.removeAll(currentPool);
        Set<Long> removed = new TreeSet<>(currentPool);
        removed.removeAll(nextPool);
        RoleResourceCleanup cleanup = roleGateway.countResourcesOutsidePool(tenantId, nextPool);
        boolean sessionInvalidated = !currentPool.equals(nextPool) || cleanup.changed();
        return new TenantPoolChange(added, removed, nextPool, cleanup, sessionInvalidated);
    }

    private static Set<Long> union(Collection<Long> first, Collection<Long> second) {
        Set<Long> result = new LinkedHashSet<>();
        if (first != null) {
            result.addAll(first);
        }
        if (second != null) {
            result.addAll(second);
        }
        return result;
    }
}
