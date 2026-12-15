package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindDO;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindRow;

/**
 * API-Key 绑定 DO/投影与领域对象互转。
 */
public final class ApiKeyBindConverter {

    private ApiKeyBindConverter() {
    }

    public static ApiKeyBind toDomain(ApiKeyBindRow row) {
        if (row == null) {
            return null;
        }
        return ApiKeyBind.restore(
                row.getId(), row.getTenantId(), row.getTenantCode(),
                row.getCustomerCode(), row.getCustomerName(), row.getCustomerType(),
                row.getContactPerson(), row.getContactPhone(), row.getContactEmail(), row.getRegion(),
                row.getAppKey(), row.getSecretKey(), row.getUserId(),
                row.getBindStatus() == null ? 0 : row.getBindStatus(),
                row.getBindTime(), row.getUnbindTime(), row.getBindBy(),
                row.getStatus() == null ? 0 : row.getStatus(),
                row.getSyncStatus(), row.getSyncMessage(), row.getLastSyncAt(),
                row.getRemark(), row.getExtJson(),
                row.getVersion() == null ? 0L : row.getVersion(),
                row.getCreatedAt(), row.getUpdatedAt()
        );
    }

    public static ApiKeyBindDO toDataObject(ApiKeyBind bind) {
        ApiKeyBindDO data = new ApiKeyBindDO();
        data.setId(bind.getId());
        data.setCustomerCode(bind.getCustomerCode());
        data.setCustomerName(bind.getCustomerName());
        data.setCustomerType(bind.getCustomerType());
        data.setContactPerson(bind.getContactPerson());
        data.setContactPhone(bind.getContactPhone());
        data.setContactEmail(bind.getContactEmail());
        data.setRegion(bind.getRegion());
        data.setAppKey(bind.getAppKey());
        data.setSecretKey(bind.getSecretKey());
        data.setUserId(bind.getUserId());
        data.setBindStatus(bind.getBindStatus());
        data.setBindTime(bind.getBindTime());
        data.setUnbindTime(bind.getUnbindTime());
        data.setBindBy(bind.getBindBy());
        data.setStatus(bind.getStatus());
        data.setSyncStatus(bind.getSyncStatus());
        data.setSyncMessage(bind.getSyncMessage());
        data.setLastSyncAt(bind.getLastSyncAt());
        data.setRemark(bind.getRemark());
        data.setExtJson(bind.getExtJson());
        data.setVersion(bind.getVersion());
        return data;
    }
}
