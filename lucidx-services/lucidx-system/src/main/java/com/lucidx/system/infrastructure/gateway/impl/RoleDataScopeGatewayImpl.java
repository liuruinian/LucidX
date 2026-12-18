package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.RoleDataScopeGateway;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.model.entity.RoleDataScope;
import com.lucidx.system.infrastructure.mapper.RoleDataScopeMapper;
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
        if (mapper.lockRole(roleId) == null) missing();
    }

    @Override
    public RoleDataScope find(long roleId) {
        require(roleId);
        return new RoleDataScope(mapper.organizations(roleId), mapper.departments(roleId));
    }

    @Override
    @Transactional
    public void replace(long roleId, RoleDataScope scope) {
        require(roleId);
        mapper.deleteOrganizations(roleId);
        mapper.deleteDepartments(roleId);
        scope.organizationIds().forEach(id -> mapper.insertOrganization(roleId, id));
        scope.departmentIds().forEach(id -> mapper.insertDepartment(roleId, id));
    }

    private void require(long roleId) {
        if (roles.findById(roleId).isEmpty()) missing();
    }

    private void missing() {
        throw new ServiceException(ErrorCode.NOT_FOUND, "角色不存在或不属于当前租户");
    }
}
