package com.lucidx.system.infrastructure.gateway.impl;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.gateway.TenantResourceGateway;
import com.lucidx.system.infrastructure.mapper.TenantResourceMapper;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 企业权限池适配器。
 */
@Component
public class TenantResourceGatewayImpl implements TenantResourceGateway {

	private static final String SOURCE_PACKAGE = "PACKAGE";
	private static final String SOURCE_MANUAL = "MANUAL";

	private final TenantResourceMapper tenantResourceMapper;
	private final ResourceGateway resources;

	public TenantResourceGatewayImpl(TenantResourceMapper tenantResourceMapper, ResourceGateway resources) {
		this.tenantResourceMapper = tenantResourceMapper;
		this.resources = resources;
	}

	@Override
	public Set<Long> findResourceIds(long tenantId) {
		return new LinkedHashSet<>(this.tenantResourceMapper.selectResourceIds(tenantId));
	}

	@Override
	public Set<Long> findPackageResourceIds(long tenantId) {
		return new LinkedHashSet<>(this.tenantResourceMapper.selectResourceIdsBySource(tenantId, SOURCE_PACKAGE));
	}

	@Override
	public Set<Long> findManualResourceIds(long tenantId) {
		return new LinkedHashSet<>(this.tenantResourceMapper.selectResourceIdsBySource(tenantId, SOURCE_MANUAL));
	}

	@Override
	@Transactional
	public void replaceManual(long tenantId, Collection<Long> resourceIds) {
		this.resources.lockByIds(resourceIds);
		this.tenantResourceMapper.deleteByTenantIdAndSource(tenantId, SOURCE_MANUAL);
		if (resourceIds == null || resourceIds.isEmpty()) {
			return;
		}
		this.tenantResourceMapper.insertManualBatch(tenantId, new LinkedHashSet<>(resourceIds));
	}

	@Override
	@Transactional
	public void replacePackage(long tenantId, Collection<Long> resourceIds) {
		this.resources.lockByIds(resourceIds);
		this.tenantResourceMapper.deleteByTenantIdAndSource(tenantId, SOURCE_PACKAGE);
		if (resourceIds == null || resourceIds.isEmpty()) {
			return;
		}
		this.tenantResourceMapper.insertPackageBatch(tenantId, new LinkedHashSet<>(resourceIds));
	}

	@Override
	public void deleteByTenantId(long tenantId) {
		this.tenantResourceMapper.deleteByTenantId(tenantId);
	}
}
