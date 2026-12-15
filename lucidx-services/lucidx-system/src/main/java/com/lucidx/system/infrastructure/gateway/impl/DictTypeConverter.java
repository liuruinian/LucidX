package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.model.entity.DictType;
import com.lucidx.system.infrastructure.dataobject.DictTypeDO;

/**
 * 字典类型领域对象与数据对象互转。
 */
final class DictTypeConverter {

    private DictTypeConverter() {
    }

    static DictTypeDO toDataObject(DictType dictType) {
        DictTypeDO dataObject = new DictTypeDO();
        dataObject.setId(dictType.getId());
        dataObject.setTypeCode(dictType.getTypeCode());
        dataObject.setTypeName(dictType.getTypeName());
        dataObject.setDescription(dictType.getDescription());
        dataObject.setSystemFlag(dictType.isSystemFlag());
        dataObject.setStatus(dictType.getStatus());
        return dataObject;
    }

    static DictType toDomain(DictTypeDO dataObject) {
        return DictType.restore(
                dataObject.getId(),
                dataObject.getTypeCode(),
                dataObject.getTypeName(),
                dataObject.getDescription(),
                Boolean.TRUE.equals(dataObject.getSystemFlag()),
                dataObject.getStatus());
    }
}
