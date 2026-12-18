package com.lucidx.system.domain.gateway;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.Organization;
import com.lucidx.system.domain.model.entity.OrganizationReference;

import java.util.List;
import java.util.Optional;

public interface OrganizationGateway {
    Optional<Organization> findById(long id);

    Optional<Organization> lockById(long id);

    PageResult<Organization> page(String keyword, String status, int pageNum, int pageSize);

    List<Organization> listAll();

    boolean existsByCode(String code, Long excludeId);

    void insert(Organization organization);

    void update(Organization organization);

    void deleteById(long id);

    List<OrganizationReference> listByTenant(long tenantId);
}
