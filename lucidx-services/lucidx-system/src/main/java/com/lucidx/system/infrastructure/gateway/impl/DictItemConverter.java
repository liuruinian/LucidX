package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.infrastructure.dataobject.DictItemDO;

/**
 * 字典项领域对象与数据对象互转。
 */
final class DictItemConverter {

    private DictItemConverter() {
    }

    static DictItemDO toDataObject(DictItem dictItem) {
        DictItemDO dataObject = new DictItemDO();
        dataObject.setId(dictItem.getId());
        dataObject.setTypeCode(dictItem.getTypeCode());
        dataObject.setLabel(dictItem.getLabel());
        dataObject.setValue(dictItem.getValue());
        dataObject.setSortNo(dictItem.getSortNo());
        dataObject.setStatus(dictItem.getStatus());
        dataObject.setRemark(dictItem.getRemark());
        return dataObject;
    }

    static DictItem toDomain(DictItemDO dataObject) {
        return DictItem.restore(
                dataObject.getId(),
                dataObject.getTypeCode(),
                dataObject.getLabel(),
                dataObject.getValue(),
                dataObject.getSortNo() == null ? 0 : dataObject.getSortNo(),
                dataObject.getStatus(),
                dataObject.getRemark());
    }
}
