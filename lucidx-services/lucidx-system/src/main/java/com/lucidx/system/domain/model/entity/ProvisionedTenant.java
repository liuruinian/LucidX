package com.lucidx.system.domain.model.entity;
public record ProvisionedTenant(
    long tenantId,
    long organizationId,
    long departmentId,
    long administratorId,
    long roleId,
    long packageId
) {
}
