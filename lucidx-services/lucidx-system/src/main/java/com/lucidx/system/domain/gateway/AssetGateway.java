// lucidx-codegen:v1 system:asset
package com.lucidx.system.domain.gateway;

import java.util.Optional;
import java.util.Set;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.Asset;
import org.jspecify.annotations.Nullable;

public interface AssetGateway {
	PageResult<Asset> page(String code, int pageNum, int pageSize, @Nullable String orderBy,
			@Nullable String orderDirection);

	default PageResult<Asset> page(String code, int pageNum, int pageSize) {
		return page(code, pageNum, pageSize, null, null);
	}

	Optional<Asset> find(long id);

	void insert(Asset value);

	void update(Asset value, Set<String> submitted);

	void delete(long id);
}
