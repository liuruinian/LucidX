package com.lucidx.system.infrastructure.gateway.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.OrganizationGateway;
import com.lucidx.system.domain.model.entity.Organization;
import com.lucidx.system.domain.model.entity.OrganizationReference;
import com.lucidx.system.infrastructure.dataobject.OrganizationDO;
import com.lucidx.system.infrastructure.mapper.OrganizationMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class OrganizationGatewayImpl implements OrganizationGateway {
    private final OrganizationMapper mapper;

    public OrganizationGatewayImpl(OrganizationMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<Organization> findById(long id) {
        return Optional.ofNullable(mapper.selectById(id)).map(this::domain);
    }

    @Override
    public Optional<Organization> lockById(long id) {
        return Optional.ofNullable(mapper.lockById(id)).map(this::domain);
    }

    @Override
    public PageResult<Organization> page(String keyword, String status, int pageNum, int pageSize) {
        var result = mapper.selectPage(new Page<OrganizationDO>(pageNum, pageSize),
            Wrappers.<OrganizationDO>lambdaQuery()
                .and(keyword != null && !keyword.isBlank(), query -> query
                    .apply("lower(organization_code) like lower({0})", "%" + keyword + "%")
                    .or().apply("lower(organization_name) like lower({0})", "%" + keyword + "%"))
                .eq(status != null && !status.isBlank(), OrganizationDO::getStatus, status)
                .orderByAsc(OrganizationDO::getSortNo, OrganizationDO::getId));
        return PageResult.of(result.getRecords().stream().map(this::domain).toList(), result.getTotal(), pageNum, pageSize);
    }

    @Override
    public List<Organization> listAll() {
        return mapper.selectList(Wrappers.<OrganizationDO>lambdaQuery()
            .orderByAsc(OrganizationDO::getSortNo, OrganizationDO::getId)).stream().map(this::domain).toList();
    }

    @Override
    public boolean existsByCode(String code, Long excludeId) {
        return mapper.exists(Wrappers.<OrganizationDO>lambdaQuery().apply("lower(organization_code) = lower({0})", code)
            .ne(excludeId != null, OrganizationDO::getId, excludeId));
    }

    @Override
    public void insert(Organization value) {
        OrganizationDO data = new OrganizationDO();
        data.setId(value.id());
        data.setOrganizationCode(value.organizationCode());
        data.setOrganizationName(value.organizationName());
        data.setSortNo(value.sortNo());
        data.setStatus(value.status());
        try {
            mapper.insert(data);
        } catch (DuplicateKeyException error) {
            throw new ServiceException(ErrorCode.CONFLICT, "组织编码已存在");
        }
    }

    @Override
    public void update(Organization value) {
        int rows = mapper.update(new OrganizationDO(), Wrappers.<OrganizationDO>lambdaUpdate().eq(OrganizationDO::getId, value.id())
            .set(OrganizationDO::getOrganizationName, value.organizationName())
            .set(OrganizationDO::getSortNo, value.sortNo()).set(OrganizationDO::getStatus, value.status()));
        requireChanged(rows);
    }

    @Override
    public void deleteById(long id) {
        requireChanged(mapper.deleteById(id));
    }

    @Override
    public List<OrganizationReference> listByTenant(long tenantId) {
        return mapper.listByTenant(tenantId);
    }

    private Organization domain(OrganizationDO data) {
        return new Organization(data.getId(), data.getOrganizationCode(), data.getOrganizationName(), data.getSortNo(), data.getStatus());
    }

    private void requireChanged(int rows) {
        if (rows == 0) throw new ServiceException(ErrorCode.NOT_FOUND, "组织不存在或不属于当前租户");
    }
}
