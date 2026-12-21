// lucidx-codegen:v1 system:asset
package com.lucidx.system.domain.gateway;

import java.util.Optional;
import java.util.Set;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.Asset;

public interface AssetGateway {
    PageResult<Asset> page(String code, int pageNum, int pageSize);

    Optional<Asset> find(long id);

    void insert(Asset value);

    void update(Asset value, Set<String> submitted);

    void delete(long id);
}
