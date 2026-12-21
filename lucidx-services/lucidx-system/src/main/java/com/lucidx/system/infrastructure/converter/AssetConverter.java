// lucidx-codegen:v1 system:asset
package com.lucidx.system.infrastructure.converter;

import com.lucidx.system.domain.model.entity.Asset;
import com.lucidx.system.infrastructure.dataobject.AssetDO;

public final class AssetConverter {
    private AssetConverter() {
    }

    public static Asset toDomain(AssetDO source) {
        return new Asset(
            source.getId(),
            source.getCode(),
            source.getName(),
            source.getQuantity(),
            source.getEnabled(),
            source.getEmail()
        );
    }

    public static AssetDO toRow(Asset source) {
        var row = new AssetDO();
        row.setId(source.id());
        row.setCode(source.code());
        row.setName(source.name());
        row.setQuantity(source.quantity());
        row.setEnabled(source.enabled());
        row.setEmail(source.email());
        return row;
    }
}
