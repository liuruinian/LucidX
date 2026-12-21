package com.lucidx.system.infrastructure.gateway.impl;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.RoleDataScopeGateway;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.model.entity.RoleDataScope;
import com.lucidx.system.infrastructure.mapper.RoleDataScopeMapper;
import com.lucidx.system.infrastructure.mapper.RoleDataScopeMapper.Scope;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class RoleDataScopeGatewayImpl implements RoleDataScopeGateway {
	private final RoleGateway roles;
	private final RoleDataScopeMapper mapper;

	public RoleDataScopeGatewayImpl(RoleGateway roles, RoleDataScopeMapper mapper) {
		this.roles = roles;
		this.mapper = mapper;
	}

	@Override
	public void lockRole(long roleId) {
		if (this.mapper.lockRole(roleId) == null) {
			missing();
		}
	}

	@Override
	public RoleDataScope find(long roleId) {
		require(roleId);
		return new RoleDataScope(this.mapper.organizations(roleId), this.mapper.departments(roleId));
	}

	@Override
	public Map<Long, RoleDataScope> findByRoles(Collection<Long> roleIds) {
		if (roleIds.isEmpty()) {
			return Map.of();
		}
		Set<Long> unique = new HashSet<>(roleIds);
		if (TenantContextHolder.require().platformWide() || this.roles.findByIds(unique).size() != unique.size()) {
			missing();
		}

		Map<Long, List<Long>> organizations = groupByRole(this.mapper.organizationsByRole(unique));
		Map<Long, List<Long>> departments = groupByRole(this.mapper.departmentsByRole(unique));
		Map<Long, RoleDataScope> result = new HashMap<>();
		for (Long id : unique) {
			result.put(id, new RoleDataScope(organizations.get(id), departments.get(id)));
		}
		return result;
	}

	private Map<Long, List<Long>> groupByRole(List<Scope> scopes) {
		return scopes.stream()
			.collect(Collectors.groupingBy(Scope::roleId, Collectors.mapping(Scope::targetId, Collectors.toList())));
	}

	@Override
	@Transactional
	public void replace(long roleId, RoleDataScope scope) {
		require(roleId);
		this.mapper.deleteOrganizations(roleId);
		this.mapper.deleteDepartments(roleId);
		scope.organizationIds().forEach(id -> this.mapper.insertOrganization(roleId, id));
		scope.departmentIds().forEach(id -> this.mapper.insertDepartment(roleId, id));
	}

	private void require(long roleId) {
		if (this.roles.findById(roleId).isEmpty()) {
			missing();
		}
	}

	private void missing() {
		throw new ServiceException(ErrorCode.NOT_FOUND, "角色不存在或不属于当前租户");
	}
}
