package com.lucidx.system.infrastructure.gateway.impl;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.RoleResourceCleanup;
import com.lucidx.system.infrastructure.dataobject.RoleDO;
import com.lucidx.system.infrastructure.dataobject.RolePageRow;
import com.lucidx.system.infrastructure.mapper.RoleMapper;
import com.lucidx.system.infrastructure.mapper.RoleResourceMapper;
import com.lucidx.system.infrastructure.mapper.UserRoleMapper;
import org.jspecify.annotations.Nullable;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 角色持久化适配器。
 */
@Component
public class RoleGatewayImpl implements RoleGateway {

	private final RoleMapper roleMapper;
	private final RoleResourceMapper roleResourceMapper;
	private final UserRoleMapper userRoleMapper;
	private final ResourceGateway resources;

	public RoleGatewayImpl(RoleMapper roleMapper, RoleResourceMapper roleResourceMapper,
			UserRoleMapper userRoleMapper, ResourceGateway resources) {
		this.roleMapper = roleMapper;
		this.roleResourceMapper = roleResourceMapper;
		this.userRoleMapper = userRoleMapper;
		this.resources = resources;
	}

	@Override
	public Optional<Role> findById(long roleId) {
		return Optional.ofNullable(this.roleMapper.selectById(roleId)).map(RoleConverter::toDomain);
	}

	@Override
	public Optional<Role> findByCode(String roleCode) {
		if (roleCode == null || roleCode.isBlank()) {
			return Optional.empty();
		}
		return Optional.ofNullable(this.roleMapper.selectOne(Wrappers.<RoleDO>lambdaQuery()
			.eq(RoleDO::getRoleCode, roleCode)
			.last("limit 1"))).map(RoleConverter::toDomain);
	}

	@Override
	public boolean existsByCode(String roleCode) {
		return this.roleMapper.exists(Wrappers.<RoleDO>lambdaQuery().eq(RoleDO::getRoleCode, roleCode));
	}

	@Override
	public PageResult<PageItem> pageWithTenant(@Nullable String keyword, @Nullable String status,
			int pageNum, int pageSize, @Nullable String orderBy, @Nullable String orderDirection) {
		String pattern = keyword == null || keyword.isBlank() ? null : "%" + keyword + "%";
		String state = status == null || status.isBlank() ? null : status;
		boolean overview = TenantContextHolder.require().platformWide();
		List<RolePageRow> rows = this.roleMapper.selectPageWithTotal(
			new Page<>(pageNum, pageSize, false), pattern, state, overview,
			orderBy == null ? null : orderBy.trim().toLowerCase(java.util.Locale.ROOT),
			"DESC".equalsIgnoreCase(orderDirection));
		List<RolePageRow> counted = rows;
		if (rows.isEmpty() && pageNum > 1) {
			// 超出最后一页时没有窗口值，仅此情况补读首条。
			counted = this.roleMapper.selectPageWithTotal(new Page<>(1, 1, false), pattern, state, overview,
				orderBy == null ? null : orderBy.trim().toLowerCase(java.util.Locale.ROOT),
				"DESC".equalsIgnoreCase(orderDirection));
		}
		long total = counted.isEmpty() ? 0L : counted.getFirst().getRowTotal();
		List<PageItem> records = rows.stream()
			.map(row -> new PageItem(RoleConverter.toDomain(row), row.getTenantCode(), row.getTenantName()))
			.toList();
		return PageResult.of(records, total, pageNum, pageSize);
	}

	@Override
	public void insert(Role role) {
		try {
			this.roleMapper.insert(RoleConverter.toDataObject(role));
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT, "角色编码已存在: " + role.getRoleCode(), failure);
		}
	}

	@Override
	public void update(Role role) {
		RoleDO patch = new RoleDO();
		int rows = this.roleMapper.update(patch, Wrappers.<RoleDO>lambdaUpdate()
			.eq(RoleDO::getId, role.getId())
			.set(RoleDO::getRoleName, role.getRoleName())
			.set(RoleDO::getDataScope, role.getDataScope())
			.set(RoleDO::getStatus, role.getStatus()));
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "角色不存在或不属于当前租户: " + role.getId());
		}
	}

	@Override
	@Transactional
	public void deleteById(long roleId) {
		int rows = this.roleMapper.deleteById(roleId);
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "角色不存在或不属于当前租户: " + roleId);
		}
		// 角色删了，授权快照与用户绑定也要清：否则重建同编码角色会"继承"旧授权或留下幽灵关系
		this.roleResourceMapper.deleteByRoleId(roleId);
		this.userRoleMapper.deleteByRoleId(roleId);
	}

	@Override
	public Set<Long> findResourceIds(long roleId) {
		requireVisibleRole(roleId);
		return new LinkedHashSet<>(this.roleResourceMapper.selectResourceIds(roleId));
	}

	@Override
	public List<Role> findByIds(Collection<Long> roleIds) {
		if (roleIds == null || roleIds.isEmpty()) {
			return List.of();
		}
		// 同一事务内可能通过不同的集合重复校验角色归属，固定参数顺序以复用 MyBatis 一级缓存。
		List<Long> ordered = roleIds.stream()
			.sorted()
			.toList();
		LambdaQueryWrapper<RoleDO> query = Wrappers.<RoleDO>lambdaQuery()
			.in(RoleDO::getId, ordered);
		return this.roleMapper.selectList(query)
			.stream()
			.map(RoleConverter::toDomain)
			.toList();
	}

	@Override
	public Set<Long> findResourceIdsByRoleIds(Collection<Long> roleIds) {
		if (roleIds == null || roleIds.isEmpty()) {
			return Set.of();
		}
		Set<Long> union = new LinkedHashSet<>();
		grantsByRole(roleIds).values().forEach(union::addAll);
		return union;
	}

	@Override
	public Map<Long, Set<Long>> grantsByRole(Collection<Long> roleIds) {
		if (roleIds == null || roleIds.isEmpty()) {
			return Map.of();
		}
		LxTenant tenant = TenantContextHolder.require();
		if (tenant.platformWide()) {
			throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED);
		}
		Map<Long, Set<Long>> grouped = new HashMap<>();
		for (RoleResourceMapper.Grant grant : this.roleResourceMapper.selectGrants(tenant.tenantId(), roleIds)) {
			grouped.computeIfAbsent(grant.roleId(), ignored -> new LinkedHashSet<>())
				.add(grant.resourceId());
		}
		return grouped;
	}

	@Override
	@Transactional
	public void replaceResources(long roleId, Collection<Long> resourceIds) {
		requireVisibleRole(roleId);
		this.resources.lockByIds(resourceIds);
		this.roleResourceMapper.deleteByRoleId(roleId);
		if (resourceIds == null || resourceIds.isEmpty()) {
			return;
		}
		this.roleResourceMapper.insertBatch(roleId, new LinkedHashSet<>(resourceIds));
	}

	@Override
	public RoleResourceCleanup countResourcesOutsidePool(long tenantId, Collection<Long> allowedResourceIds) {
		long rows = this.roleResourceMapper.countCrossTenantOutsidePool(tenantId, allowedResourceIds);
		long roles = this.roleResourceMapper.countCrossTenantAffectedRolesOutsidePool(tenantId, allowedResourceIds);
		return new RoleResourceCleanup(rows, roles);
	}

	@Override
	@Transactional
	public RoleResourceCleanup removeResourcesOutsidePool(long tenantId, Collection<Long> allowedResourceIds) {
		RoleResourceCleanup cleanup = countResourcesOutsidePool(tenantId, allowedResourceIds);
		if (cleanup.deletedRows() > 0) {
			this.roleResourceMapper.deleteCrossTenantOutsidePool(tenantId, allowedResourceIds);
		}
		return cleanup;
	}

	private void requireVisibleRole(long roleId) {
		if (findById(roleId).isEmpty()) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "角色不存在或不属于当前租户: " + roleId);
		}
	}
}
