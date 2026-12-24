package com.lucidx.system.domain.gateway;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.lucidx.system.domain.model.entity.Department;
import com.lucidx.system.domain.model.entity.OrganizationReference;

public interface DepartmentGateway {
	Optional<Department> findById(long id);

	List<Department> listByOrganization(long organizationId);

	List<Department> listAll();

	List<Department> findByIds(Collection<Long> ids);

	boolean existsByCode(long organizationId, String code, Long excludeId);

	void insert(Department department);

	void update(Department department, String expectedRevision);

	void deleteById(long id, String expectedRevision);

	List<OrganizationReference> organizationReferences(long organizationId);

	List<OrganizationReference> references(long departmentId);
}
