package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.infrastructure.mapper.TenantResourceMapper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 企业权限池适配器。
 */
@Component
public class TenantResourceGatewayImpl implements TenantResourceGateway {

    private static final String SOURCE_PACKAGE = "PACKAGE";
    private static final String SOURCE_MANUAL = "MANUAL";

    private final TenantResourceMapper tenantResourceMapper;

    public TenantResourceGatewayImpl(TenantResourceMapper tenantResourceMapper) {
        this.tenantResourceMapper = tenantResourceMapper;
    }

    @Override
    public Set<Long> findResourceIds(long tenantId) {
        return new LinkedHashSet<>(tenantResourceMapper.selectResourceIds(tenantId));
    }

    @Override
    public Set<Long> findPackageResourceIds(long tenantId) {
        return new LinkedHashSet<>(tenantResourceMapper.selectResourceIdsBySource(tenantId, SOURCE_PACKAGE));
    }

    @Override
    public Set<Long> findManualResourceIds(long tenantId) {
        return new LinkedHashSet<>(tenantResourceMapper.selectResourceIdsBySource(tenantId, SOURCE_MANUAL));
    }

    @Override
    @Transactional
    public void replaceManual(long tenantId, Collection<Long> resourceIds) {
        tenantResourceMapper.deleteByTenantIdAndSource(tenantId, SOURCE_MANUAL);
        if (resourceIds == null || resourceIds.isEmpty()) {
            return;
        }
        tenantResourceMapper.insertManualBatch(tenantId, new LinkedHashSet<>(resourceIds));
    }

    @Override
    @Transactional
    public void replacePackage(long tenantId, Collection<Long> resourceIds) {
        tenantResourceMapper.deleteByTenantIdAndSource(tenantId, SOURCE_PACKAGE);
        if (resourceIds == null || resourceIds.isEmpty()) {
            return;
        }
        tenantResourceMapper.insertPackageBatch(tenantId, new LinkedHashSet<>(resourceIds));
    }

    @Override
    public void deleteByTenantId(long tenantId) {
        tenantResourceMapper.deleteByTenantId(tenantId);
    }
}
