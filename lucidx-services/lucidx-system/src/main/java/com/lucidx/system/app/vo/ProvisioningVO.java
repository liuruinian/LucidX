package com.lucidx.system.app.vo;
import com.lucidx.system.domain.model.entity.ProvisionedTenant;

public record ProvisioningVO(
    long tenantId,
    long organizationId,
    long departmentId,
    long administratorId,
    long roleId,
    long packageId
) {
    public static ProvisioningVO from(ProvisionedTenant result) {
        return new ProvisioningVO(
            result.tenantId(),
            result.organizationId(),
            result.departmentId(),
            result.administratorId(),
            result.roleId(),
            result.packageId()
        );
    }
}
