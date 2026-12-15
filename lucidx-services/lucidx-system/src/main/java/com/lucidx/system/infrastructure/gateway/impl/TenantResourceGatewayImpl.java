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

    private final TenantResourceMapper tenantResourceMapper;

    public TenantResourceGatewayImpl(TenantResourceMapper tenantResourceMapper) {
        this.tenantResourceMapper = tenantResourceMapper;
    }

    @Override
    public Set<Long> findResourceIds(long tenantId) {
        return new LinkedHashSet<>(tenantResourceMapper.selectResourceIds(tenantId));
    }

    @Override
    @Transactional
    public void replace(long tenantId, Collection<Long> resourceIds) {
        tenantResourceMapper.deleteByTenantId(tenantId);
        if (resourceIds == null || resourceIds.isEmpty()) {
            return;
        }
        tenantResourceMapper.insertBatch(tenantId, new LinkedHashSet<>(resourceIds));
    }
}
