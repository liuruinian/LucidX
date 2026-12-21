package com.lucidx.system.app.service;

import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.ability.DepartmentHierarchy;
import com.lucidx.system.domain.gateway.DepartmentGateway;
import com.lucidx.system.domain.gateway.OrganizationGateway;
import com.lucidx.system.domain.gateway.RoleDataScopeGateway;
import com.lucidx.system.domain.model.entity.Department;
import com.lucidx.system.domain.model.entity.Organization;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.RoleDataScope;

import org.springframework.stereotype.Service;

/**
 * 与角色创建、更新共享外层事务；组织行锁使范围验证与目录修改互斥。
 */
@Service
public class RoleDataScopeService {
	private final RoleDataScopeGateway scopes;
	private final OrganizationGateway organizations;
	private final DepartmentGateway departments;

	public RoleDataScopeService(RoleDataScopeGateway scopes, OrganizationGateway organizations,
			DepartmentGateway departments) {
		this.scopes = scopes;
		this.organizations = organizations;
		this.departments = departments;
	}

	public boolean save(Role role, List<Long> organizationIds, List<Long> departmentIds) {
		RoleDataScope requested = new RoleDataScope(organizationIds, departmentIds);
		if (!"CUSTOM".equals(role.getDataScope()) && !requested.emptySelection()) {
			reject("只有 CUSTOM 可以选择组织或部门");
		}
		List<Department> selected = this.departments.findByIds(requested.departmentIds());
		if (selected.size() != requested.departmentIds().size()) {
			reject("部门不存在或不属于当前租户");
		}
		SortedSet<Long> orgIds = new TreeSet<>(requested.organizationIds());
		selected.forEach(department -> orgIds.add(department.organizationId()));
		for (long id : orgIds) {
			Organization org = this.organizations.lockById(id).orElseThrow(() -> invalid("组织不存在或不属于当前租户"));
			if (!org.active()) {
				reject("自定义范围包含停用组织");
			}
			Map<Long, Department> index = DepartmentHierarchy.index(this.departments.listByOrganization(id));
			for (Department department : selected) {
				if (department.organizationId().equals(id)
					&& !DepartmentHierarchy.activePath(index.get(department.id()), index)) {
						reject("自定义范围包含停用部门或祖先");
					}
			}
		}
		RoleDataScope existing = this.scopes.find(role.getId());
		if (existing.equals(requested)) {
			return false;
		}
		this.scopes.replace(role.getId(), requested);
		return true;
	}

	public void lock(long roleId) {
		this.scopes.lockRole(roleId);
	}

	private void reject(String message) {
		throw invalid(message);
	}

	private ServiceException invalid(String message) {
		return new ServiceException(ErrorCode.PARAM_INVALID, message);
	}
}
