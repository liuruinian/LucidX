package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.system.domain.model.entity.ProductPackage;
import com.lucidx.system.infrastructure.dataobject.ProductPackageDO;

/**
 * 产品包领域对象与数据对象互转（手写，保证字段变更编译期可见）。
 */
final class ProductPackageConverter {

    private ProductPackageConverter() {
    }

    static ProductPackageDO toDataObject(ProductPackage productPackage) {
        ProductPackageDO dataObject = new ProductPackageDO();
        dataObject.setId(productPackage.getId());
        dataObject.setPackageCode(productPackage.getPackageCode());
        dataObject.setPackageName(productPackage.getPackageName());
        dataObject.setRemark(productPackage.getRemark());
        return dataObject;
    }

    static ProductPackage toDomain(ProductPackageDO dataObject) {
        return ProductPackage.restore(
                dataObject.getId(),
                dataObject.getPackageCode(),
                dataObject.getPackageName(),
                dataObject.getRemark());
    }
}
