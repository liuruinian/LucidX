package com.lucidx.system.domain.gateway;

import com.lucidx.system.domain.model.entity.Department;
import com.lucidx.system.domain.model.entity.OrganizationReference;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DepartmentGateway {
    Optional<Department> findById(long id);

    List<Department> listByOrganization(long organizationId);

    List<Department> listAll();

    List<Department> findByIds(Collection<Long> ids);

    boolean existsByCode(long organizationId, String code, Long excludeId);

    void insert(Department department);

    void update(Department department);

    void deleteById(long id);

    List<OrganizationReference> organizationReferences(long organizationId);

    List<OrganizationReference> references(long departmentId);
}
