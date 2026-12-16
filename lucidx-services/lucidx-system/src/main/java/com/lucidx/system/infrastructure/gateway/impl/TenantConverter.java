package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.model.entity.Tenant;
import com.lucidx.system.infrastructure.dataobject.TenantDO;

/**
 * 领域对象与数据对象互转。
 *
 * <p>刻意不做通用 BeanUtils 拷贝：字段名一致时看似省事，但多一个字段、少一个字段都不会报错，
 * 上线后才发现 {@code maxUsers} 永远为 null。手写转换多写几行，换来编译期检查。</p>
 */
final class TenantConverter {

    private TenantConverter() {
    }

    static TenantDO toDataObject(Tenant tenant) {
        TenantDO dataObject = new TenantDO();
        dataObject.setId(tenant.getId());
        dataObject.setTenantCode(tenant.getTenantCode());
        dataObject.setTenantName(tenant.getTenantName());
        dataObject.setTenantType(tenant.getTenantType());
        dataObject.setIsolationMode(tenant.getIsolationMode());
        dataObject.setSchemaName(tenant.getSchemaName());
        dataObject.setDsKey(tenant.getDsKey());
        dataObject.setStatus(tenant.getStatus());
        dataObject.setExpireAt(tenant.getExpireAt());
        dataObject.setMaxUsers(tenant.getMaxUsers());
        dataObject.setSessionVersion(tenant.getSessionVersion());
        dataObject.setPackageId(tenant.getPackageId());
        dataObject.setContactPerson(tenant.getContactPerson());
        dataObject.setContactPhone(tenant.getContactPhone());
        dataObject.setBoundDomain(tenant.getBoundDomain());
        return dataObject;
    }

    static Tenant toDomain(TenantDO dataObject) {
        return Tenant.restore(
                dataObject.getId(),
                dataObject.getTenantCode(),
                dataObject.getTenantName(),
                dataObject.getTenantType(),
                dataObject.getIsolationMode(),
                dataObject.getSchemaName(),
                dataObject.getDsKey(),
                dataObject.getStatus(),
                dataObject.getExpireAt(),
                dataObject.getMaxUsers(),
                dataObject.getSessionVersion() == null ? 0L : dataObject.getSessionVersion(),
                dataObject.getContactPerson() == null ? "" : dataObject.getContactPerson(),
                dataObject.getContactPhone() == null ? "" : dataObject.getContactPhone(),
                dataObject.getBoundDomain() == null ? "" : dataObject.getBoundDomain(),
                dataObject.getPackageId());
    }
}
