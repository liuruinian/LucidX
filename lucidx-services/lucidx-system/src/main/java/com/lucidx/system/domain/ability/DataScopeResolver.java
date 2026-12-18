package com.lucidx.system.domain.ability;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopeType;
import com.lucidx.system.domain.model.entity.Department;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.RoleDataScope;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 只接收已授予当前操作的有效角色；主部门与兼职分开，不在此扩展功能权限。
 */
public final class DataScopeResolver {
    private DataScopeResolver() {
    }

    public static DataScopePolicy resolve(Long tenantId, Long userId, Long version, String operation,
                                          List<Role> operationRoles, Long primaryDepartmentId,
                                          List<Department> departments, Set<Long> activeOrganizations,
                                          Map<Long, RoleDataScope> custom) {
        var index = DepartmentHierarchy.index(departments);
        Set<Long> validDepartments = new HashSet<>();
        for (var department : departments) {
            if (activeOrganizations.contains(department.organizationId()) && DepartmentHierarchy.activePath(department, index)) {
                validDepartments.add(department.id());
            }
        }
        Department primary = validDepartments.contains(primaryDepartmentId) ? index.get(primaryDepartmentId) : null;
        boolean all = false;
        boolean self = false;
        Set<Long> departmentIds = new HashSet<>();
        Set<Long> organizationIds = new HashSet<>();
        for (Role role : operationRoles) {
            if (!role.active()) continue;
            DataScopeType type;
            try {
                type = DataScopeType.valueOf(role.getDataScope());
            } catch (RuntimeException ex) {
                throw new ServiceException(ErrorCode.FORBIDDEN, "角色数据策略无效");
            }
            switch (type) {
                case ALL -> all = true;
                case SELF -> self = true;
                case DEPT -> {
                    if (primary != null) departmentIds.add(primary.id());
                }
                case DEPT_TREE -> {
                    if (primary != null) {
                        for (Long id : validDepartments) {
                            Department node = index.get(id);
                            while (node != null) {
                                if (node.id().equals(primary.id())) {
                                    departmentIds.add(id);
                                    break;
                                }
                                node = node.parentId() == 0 ? null : index.get(node.parentId());
                            }
                        }
                    }
                }
                case CUSTOM -> {
                    RoleDataScope scope = custom.get(role.getId());
                    if (scope == null) throw new ServiceException(ErrorCode.FORBIDDEN, "自定义数据策略缺失");
                    scope.departmentIds().stream().filter(validDepartments::contains).forEach(departmentIds::add);
                    scope.organizationIds().stream().filter(activeOrganizations::contains).forEach(organizationIds::add);
                }
            }
        }
        return new DataScopePolicy(tenantId, userId, version, operation, all, self, departmentIds, organizationIds,
            primary == null ? null : primary.id(), primary == null ? null : primary.organizationId());
    }
}
