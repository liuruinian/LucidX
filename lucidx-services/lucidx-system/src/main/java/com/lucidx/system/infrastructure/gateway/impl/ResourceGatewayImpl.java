package com.lucidx.system.infrastructure.gateway.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.model.entity.Resource;
import com.lucidx.system.domain.model.entity.ResourceRef;
import com.lucidx.system.infrastructure.dataobject.ResourceDO;
import com.lucidx.system.infrastructure.mapper.ProductPackageResourceMapper;
import com.lucidx.system.infrastructure.mapper.ResourceMapper;
import com.lucidx.system.infrastructure.mapper.RoleResourceMapper;
import com.lucidx.system.infrastructure.mapper.TenantResourceMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 资源树持久化适配器。
 *
 * <p>删除节点时必须同时清掉它在 {@code lx_sys_role_resource} 与 {@code lx_sys_tenant_resource}
 * 里的引用：这两张关系表没有外键，残留行会让"资源 ID 复用"或后续统计出现幽灵授权。</p>
 */
@Component
public class ResourceGatewayImpl implements ResourceGateway {

    private final ResourceMapper resourceMapper;
    private final RoleResourceMapper roleResourceMapper;
    private final TenantResourceMapper tenantResourceMapper;
    private final ProductPackageResourceMapper packageResourceMapper;

    public ResourceGatewayImpl(ResourceMapper resourceMapper, RoleResourceMapper roleResourceMapper,
                               TenantResourceMapper tenantResourceMapper,
                               ProductPackageResourceMapper packageResourceMapper) {
        this.resourceMapper = resourceMapper;
        this.roleResourceMapper = roleResourceMapper;
        this.tenantResourceMapper = tenantResourceMapper;
        this.packageResourceMapper = packageResourceMapper;
    }

    @Override
    public List<ResourceRef> findAll() {
        return resourceMapper.selectResourceRows().stream()
                .map(row -> new ResourceRef(row.getId(), row.getParentId(), row.getResourceType(), row.getStatus()))
                .toList();
    }

    @Override
    public List<Resource> findAllNodes() {
        return resourceMapper.selectList(Wrappers.<ResourceDO>lambdaQuery()
                        .orderByAsc(ResourceDO::getParentId)
                        .orderByAsc(ResourceDO::getSortNo)
                        .orderByAsc(ResourceDO::getId))
                .stream()
                .map(ResourceConverter::toDomain)
                .toList();
    }

    @Override
    public Optional<Resource> findById(long resourceId) {
        return Optional.ofNullable(resourceMapper.selectById(resourceId)).map(ResourceConverter::toDomain);
    }

    @Override
    public boolean existsByCode(String resourceCode) {
        return resourceMapper.exists(Wrappers.<ResourceDO>lambdaQuery()
                .eq(ResourceDO::getResourceCode, resourceCode));
    }

    @Override
    public void insert(Resource resource) {
        try {
            resourceMapper.insert(ResourceConverter.toDataObject(resource));
        } catch (DuplicateKeyException e) {
            throw new ServiceException(ErrorCode.CONFLICT, "资源编码已存在: " + resource.getResourceCode());
        }
    }

    @Override
    public void update(Resource resource) {
        ResourceDO patch = new ResourceDO();
        int rows = resourceMapper.update(patch, Wrappers.<ResourceDO>lambdaUpdate()
                .eq(ResourceDO::getId, resource.getId())
                .set(ResourceDO::getResourceName, resource.getResourceName())
                .set(ResourceDO::getPerms, resource.getPerms())
                .set(ResourceDO::getRoutePath, resource.getRoutePath())
                .set(ResourceDO::getComponent, resource.getComponent())
                .set(ResourceDO::getIcon, resource.getIcon())
                .set(ResourceDO::getSortNo, resource.getSortNo())
                .set(ResourceDO::getVisible, resource.isVisible())
                .set(ResourceDO::getHttpMethod, resource.getHttpMethod())
                .set(ResourceDO::getApiPattern, resource.getApiPattern())
                .set(ResourceDO::getStatus, resource.getStatus()));
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "资源不存在: " + resource.getId());
        }
    }

    @Override
    @Transactional
    public void deleteById(long resourceId) {
        int rows = resourceMapper.deleteById(resourceId);
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "资源不存在: " + resourceId);
        }
        roleResourceMapper.deleteByResourceId(resourceId);
        tenantResourceMapper.deleteByResourceId(resourceId);
        packageResourceMapper.deleteByResourceId(resourceId);
    }

    @Override
    public long countChildren(long resourceId) {
        return resourceMapper.selectCount(Wrappers.<ResourceDO>lambdaQuery()
                .eq(ResourceDO::getParentId, resourceId));
    }

    @Override
    public long countRoleReferences(long resourceId) {
        return roleResourceMapper.countByResourceId(resourceId);
    }

    @Override
    public long countPackageReferences(long resourceId) {
        return packageResourceMapper.countByResourceId(resourceId);
    }

    @Override
    public List<Long> findByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return resourceMapper.selectList(Wrappers.<ResourceDO>lambdaQuery()
                        .select(ResourceDO::getId)
                        .in(ResourceDO::getId, ids))
                .stream()
                .map(ResourceDO::getId)
                .toList();
    }
}
