package com.lucidx.system.domain.gateway;

import java.util.List;
import java.util.Optional;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.Organization;
import com.lucidx.system.domain.model.entity.OrganizationReference;

public interface OrganizationGateway {
	Optional<Organization> findById(long id);

	Optional<Organization> lockById(long id);

	PageResult<Organization> page(String keyword, String status, int pageNum, int pageSize);

	List<Organization> listAll();

	boolean existsByCode(String code, Long excludeId);

	void insert(Organization organization);

	void update(Organization organization, String expectedRevision);

	void deleteById(long id, String expectedRevision);

	List<OrganizationReference> listByTenant(long tenantId);
}
