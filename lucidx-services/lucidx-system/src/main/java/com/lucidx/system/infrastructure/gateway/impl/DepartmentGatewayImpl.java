package com.lucidx.system.infrastructure.gateway.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.DepartmentGateway;
import com.lucidx.system.domain.model.entity.Department;
import com.lucidx.system.domain.model.entity.OrganizationReference;
import com.lucidx.system.infrastructure.dataobject.DepartmentDO;
import com.lucidx.system.infrastructure.mapper.DepartmentMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Component
public class DepartmentGatewayImpl implements DepartmentGateway {
    private final DepartmentMapper mapper;

    public DepartmentGatewayImpl(DepartmentMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<Department> findById(long id) {
        return Optional.ofNullable(mapper.selectById(id)).map(this::domain);
    }

    @Override
    public List<Department> listByOrganization(long id) {
        return mapper.selectList(Wrappers.<DepartmentDO>lambdaQuery().eq(DepartmentDO::getOrganizationId, id)
            .orderByAsc(DepartmentDO::getSortNo, DepartmentDO::getId)).stream().map(this::domain).toList();
    }

    @Override
    public List<Department> listAll() {
        return mapper.selectList(Wrappers.<DepartmentDO>lambdaQuery()
            .orderByAsc(DepartmentDO::getSortNo, DepartmentDO::getId)).stream().map(this::domain).toList();
    }

    @Override
    public List<Department> findByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        return mapper.selectList(Wrappers.<DepartmentDO>lambdaQuery().in(DepartmentDO::getId, ids))
            .stream().map(this::domain).toList();
    }

    @Override
    public boolean existsByCode(long organizationId, String code, Long excludeId) {
        return mapper.exists(Wrappers.<DepartmentDO>lambdaQuery().eq(DepartmentDO::getOrganizationId, organizationId)
            .apply("lower(department_code) = lower({0})", code).ne(excludeId != null, DepartmentDO::getId, excludeId));
    }

    @Override
    public void insert(Department value) {
        DepartmentDO data = new DepartmentDO();
        data.setId(value.id());
        data.setOrganizationId(value.organizationId());
        data.setParentId(value.parentId());
        data.setDepartmentCode(value.departmentCode());
        data.setDepartmentName(value.departmentName());
        data.setSortNo(value.sortNo());
        data.setStatus(value.status());
        try {
            mapper.insert(data);
        } catch (DuplicateKeyException error) {
            throw new ServiceException(ErrorCode.CONFLICT, "同组织部门编码已存在");
        }
    }

    @Override
    public void update(Department value) {
        int rows = mapper.update(new DepartmentDO(), Wrappers.<DepartmentDO>lambdaUpdate().eq(DepartmentDO::getId, value.id())
            .set(DepartmentDO::getParentId, value.parentId()).set(DepartmentDO::getDepartmentName, value.departmentName())
            .set(DepartmentDO::getSortNo, value.sortNo()).set(DepartmentDO::getStatus, value.status()));
        requireChanged(rows);
    }

    @Override
    public void deleteById(long id) {
        requireChanged(mapper.deleteById(id));
    }

    @Override
    public List<OrganizationReference> organizationReferences(long id) {
        var result = new ArrayList<>(mapper.organizationReferences(id));
        result.addAll(mapper.scopeOrganizationReferences(id));
        return List.copyOf(result);
    }

    @Override
    public List<OrganizationReference> references(long id) {
        var result = new ArrayList<>(mapper.childReferences(id));
        result.addAll(mapper.userReferences(id));
        result.addAll(mapper.scopeDepartmentReferences(id));
        return List.copyOf(result);
    }

    private Department domain(DepartmentDO data) {
        return new Department(data.getId(), data.getOrganizationId(), data.getParentId(), data.getDepartmentCode(),
            data.getDepartmentName(), data.getSortNo(), data.getStatus());
    }

    private void requireChanged(int rows) {
        if (rows == 0) throw new ServiceException(ErrorCode.NOT_FOUND, "部门不存在或不属于当前租户");
    }
}
