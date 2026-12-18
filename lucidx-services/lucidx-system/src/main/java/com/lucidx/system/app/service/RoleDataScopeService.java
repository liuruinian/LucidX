package com.lucidx.system.app.service;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.ability.DepartmentHierarchy;
import com.lucidx.system.domain.gateway.DepartmentGateway;
import com.lucidx.system.domain.gateway.OrganizationGateway;
import com.lucidx.system.domain.gateway.RoleDataScopeGateway;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.RoleDataScope;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.TreeSet;

/**
 * 与角色创建、更新共享外层事务；组织行锁使范围验证与目录修改互斥。
 */
@Service
public class RoleDataScopeService {
    private final RoleDataScopeGateway scopes;
    private final OrganizationGateway organizations;
    private final DepartmentGateway departments;

    public RoleDataScopeService(RoleDataScopeGateway scopes, OrganizationGateway organizations, DepartmentGateway departments) {
        this.scopes = scopes;
        this.organizations = organizations;
        this.departments = departments;
    }

    public boolean save(Role role, List<Long> organizationIds, List<Long> departmentIds) {
        RoleDataScope requested = new RoleDataScope(organizationIds, departmentIds);
        if (!"CUSTOM".equals(role.getDataScope()) && !requested.emptySelection()) {
            reject("只有 CUSTOM 可以选择组织或部门");
        }
        var selected = departments.findByIds(requested.departmentIds());
        if (selected.size() != requested.departmentIds().size()) reject("部门不存在或不属于当前租户");
        var orgIds = new TreeSet<>(requested.organizationIds());
        selected.forEach(department -> orgIds.add(department.organizationId()));
        for (long id : orgIds) {
            var org = organizations.lockById(id).orElseThrow(() -> invalid("组织不存在或不属于当前租户"));
            if (!org.active()) reject("自定义范围包含停用组织");
            var index = DepartmentHierarchy.index(departments.listByOrganization(id));
            for (var department : selected) {
                if (department.organizationId().equals(id)
                    && !DepartmentHierarchy.activePath(index.get(department.id()), index)) reject("自定义范围包含停用部门或祖先");
            }
        }
        RoleDataScope existing = scopes.find(role.getId());
        if (existing.equals(requested)) return false;
        scopes.replace(role.getId(), requested);
        return true;
    }

    public void lock(long roleId) {
        scopes.lockRole(roleId);
    }

    private void reject(String message) {
        throw invalid(message);
    }

    private ServiceException invalid(String message) {
        return new ServiceException(ErrorCode.PARAM_INVALID, message);
    }
}
