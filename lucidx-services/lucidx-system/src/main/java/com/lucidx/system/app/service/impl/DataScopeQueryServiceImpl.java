package com.lucidx.system.app.service.impl;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.system.app.service.DataScopeQueryService;
import com.lucidx.system.app.service.support.PolicySubjects;
import com.lucidx.system.domain.ability.DataScopeResolver;
import com.lucidx.system.domain.gateway.DepartmentGateway;
import com.lucidx.system.domain.gateway.OrganizationGateway;
import com.lucidx.system.domain.gateway.RoleDataScopeGateway;
import com.lucidx.system.domain.gateway.UserMembershipGateway;
import com.lucidx.system.domain.model.entity.Organization;
import com.lucidx.system.domain.model.entity.Role;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DataScopeQueryServiceImpl implements DataScopeQueryService {
	private final PolicySubjects subjects;

	private final RoleDataScopeGateway custom;

	private final OrganizationGateway organizations;

	private final DepartmentGateway departments;

	private final UserMembershipGateway memberships;

	public DataScopeQueryServiceImpl(
		PolicySubjects subjects,
		RoleDataScopeGateway custom,
		OrganizationGateway organizations,
		DepartmentGateway departments,
		UserMembershipGateway memberships
	) {
		this.subjects = subjects;
		this.custom = custom;
		this.organizations = organizations;
		this.departments = departments;
		this.memberships = memberships;
	}

	@Override
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public DataScopePolicy snapshot(long tenantId, long userId, long sessionVersion, String permission) {
		DataScopePolicy.deny(tenantId, userId, sessionVersion, permission);
		return this.subjects.resolve(tenantId, userId, sessionVersion, permission, DataScopePolicy.class, grants -> {
			List<Role> roles = grants.forOperation(permission);
			List<Long> customIds = roles.stream()
				.filter(role -> "CUSTOM".equals(role.getDataScope()))
				.map(Role::getId)
				.toList();
			Set<Long> activeOrganizations = this.organizations.listAll().stream()
				.filter(Organization::active)
				.map(Organization::id)
				.collect(Collectors.toSet());
			return DataScopeResolver.resolve(
				tenantId,
				userId,
				sessionVersion,
				permission,
				roles,
				this.memberships.find(userId).primaryDepartmentId(),
				this.departments.listAll(),
				activeOrganizations,
				this.custom.findByRoles(customIds)
			);
		});
	}
}
