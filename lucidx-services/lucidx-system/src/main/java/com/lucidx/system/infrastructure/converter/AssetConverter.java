// lucidx-codegen:v1 system:asset
package com.lucidx.system.infrastructure.converter;

import com.lucidx.system.domain.model.entity.Asset;
import com.lucidx.system.infrastructure.dataobject.AssetDO;

/**
 * 资产领域对象与数据对象互转。
 */
public final class AssetConverter {
	private AssetConverter() {
	}

	/**
	 * 将数据对象重建为领域对象。
	 */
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

	/**
	 * 将领域对象转换为持久化数据对象。
	 */
	public static AssetDO toRow(Asset source) {
		AssetDO row = new AssetDO();
		row.setId(source.id());
		row.setCode(source.code());
		row.setName(source.name());
		row.setQuantity(source.quantity());
		row.setEnabled(source.enabled());
		row.setEmail(source.email());
		return row;
	}
}
