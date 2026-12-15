package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.infrastructure.dataobject.RoleDO;

/**
 * 角色领域对象与数据对象互转。
 */
final class RoleConverter {

    private RoleConverter() {
    }

    static RoleDO toDataObject(Role role) {
        RoleDO dataObject = new RoleDO();
        dataObject.setId(role.getId());
        dataObject.setRoleCode(role.getRoleCode());
        dataObject.setRoleName(role.getRoleName());
        dataObject.setDataScope(role.getDataScope());
        dataObject.setProtectedRole(role.isProtectedRole());
        dataObject.setStatus(role.getStatus());
        return dataObject;
    }

    static Role toDomain(RoleDO dataObject) {
        return Role.restore(
                dataObject.getId(),
                dataObject.getRoleCode(),
                dataObject.getRoleName(),
                dataObject.getDataScope(),
                Boolean.TRUE.equals(dataObject.getProtectedRole()),
                dataObject.getStatus());
    }
}
