package com.lucidx.system.infrastructure.gateway.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.RoleGateway;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.RoleResourceCleanup;
import com.lucidx.system.infrastructure.dataobject.RoleDO;
import com.lucidx.system.infrastructure.mapper.RoleMapper;
import com.lucidx.system.infrastructure.mapper.RoleResourceMapper;
import com.lucidx.system.infrastructure.mapper.UserRoleMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 角色持久化适配器。
 */
@Component
public class RoleGatewayImpl implements RoleGateway {

    private final RoleMapper roleMapper;
    private final RoleResourceMapper roleResourceMapper;
    private final UserRoleMapper userRoleMapper;

    public RoleGatewayImpl(RoleMapper roleMapper, RoleResourceMapper roleResourceMapper,
                           UserRoleMapper userRoleMapper) {
        this.roleMapper = roleMapper;
        this.roleResourceMapper = roleResourceMapper;
        this.userRoleMapper = userRoleMapper;
    }

    @Override
    public Optional<Role> findById(long roleId) {
        return Optional.ofNullable(roleMapper.selectById(roleId)).map(RoleConverter::toDomain);
    }

    @Override
    public Optional<Role> findByCode(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(roleMapper.selectOne(Wrappers.<RoleDO>lambdaQuery()
                .eq(RoleDO::getRoleCode, roleCode)
                .last("limit 1"))).map(RoleConverter::toDomain);
    }

    @Override
    public boolean existsByCode(String roleCode) {
        return roleMapper.exists(Wrappers.<RoleDO>lambdaQuery().eq(RoleDO::getRoleCode, roleCode));
    }

    @Override
    public PageResult<Role> page(String keyword, String status, int pageNum, int pageSize) {
        Page<RoleDO> page = roleMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<RoleDO>lambdaQuery()
                        // 大小写不敏感：管理员搜 "sales" 应该能命中 ROLE_SALES。
                        // {0} 是参数占位符，不是字符串拼接，不存在注入风险
                        .and(keyword != null && !keyword.isBlank(), wrapper -> wrapper
                                .apply("lower(role_code) like lower({0})", "%" + keyword + "%")
                                .or()
                                .apply("lower(role_name) like lower({0})", "%" + keyword + "%"))
                        .eq(status != null && !status.isBlank(), RoleDO::getStatus, status)
                        .orderByDesc(RoleDO::getCreatedAt));
        List<Role> records = page.getRecords().stream().map(RoleConverter::toDomain).toList();
        return PageResult.of(records, page.getTotal(), pageNum, pageSize);
    }

    @Override
    public void insert(Role role) {
        try {
            roleMapper.insert(RoleConverter.toDataObject(role));
        } catch (DuplicateKeyException e) {
            throw new ServiceException(ErrorCode.CONFLICT, "角色编码已存在: " + role.getRoleCode());
        }
    }

    @Override
    public void update(Role role) {
        RoleDO patch = new RoleDO();
        int rows = roleMapper.update(patch, Wrappers.<RoleDO>lambdaUpdate()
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
        int rows = roleMapper.deleteById(roleId);
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "角色不存在或不属于当前租户: " + roleId);
        }
        // 角色删了，授权快照与用户绑定也要清：否则重建同编码角色会"继承"旧授权或留下幽灵关系
        roleResourceMapper.deleteByRoleId(roleId);
        userRoleMapper.deleteByRoleId(roleId);
    }

    @Override
    public Set<Long> findResourceIds(long roleId) {
        requireVisibleRole(roleId);
        return new LinkedHashSet<>(roleResourceMapper.selectResourceIds(roleId));
    }

    @Override
    public List<Role> findByIds(Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        return roleMapper.selectList(Wrappers.<RoleDO>lambdaQuery()
                        .in(RoleDO::getId, roleIds))
                .stream()
                .map(RoleConverter::toDomain)
                .toList();
    }

    @Override
    public Set<Long> findResourceIdsByRoleIds(Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return Set.of();
        }
        return new LinkedHashSet<>(roleResourceMapper.selectResourceIdsByRoleIds(roleIds));
    }

    @Override
    @Transactional
    public void replaceResources(long roleId, Collection<Long> resourceIds) {
        requireVisibleRole(roleId);
        roleResourceMapper.deleteByRoleId(roleId);
        if (resourceIds == null || resourceIds.isEmpty()) {
            return;
        }
        roleResourceMapper.insertBatch(roleId, new LinkedHashSet<>(resourceIds));
    }

    @Override
    public RoleResourceCleanup countResourcesOutsidePool(long tenantId, Collection<Long> allowedResourceIds) {
        long rows = roleResourceMapper.countCrossTenantOutsidePool(tenantId, allowedResourceIds);
        long roles = roleResourceMapper.countCrossTenantAffectedRolesOutsidePool(tenantId, allowedResourceIds);
        return new RoleResourceCleanup(rows, roles);
    }

    @Override
    @Transactional
    public RoleResourceCleanup removeResourcesOutsidePool(long tenantId, Collection<Long> allowedResourceIds) {
        RoleResourceCleanup cleanup = countResourcesOutsidePool(tenantId, allowedResourceIds);
        if (cleanup.deletedRows() > 0) {
            roleResourceMapper.deleteCrossTenantOutsidePool(tenantId, allowedResourceIds);
        }
        return cleanup;
    }

    private void requireVisibleRole(long roleId) {
        if (findById(roleId).isEmpty()) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "角色不存在或不属于当前租户: " + roleId);
        }
    }
}
