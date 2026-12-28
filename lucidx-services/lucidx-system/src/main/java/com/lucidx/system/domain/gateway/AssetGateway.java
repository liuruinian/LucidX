// lucidx-codegen:v1 system:asset
package com.lucidx.system.domain.gateway;

import java.util.Optional;
import java.util.Set;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.Asset;
import org.jspecify.annotations.Nullable;

/**
 * 资产持久化端口。
 *
 * <p>实现必须保留租户隔离、数据范围和字段提交语义。</p>
 */
public interface AssetGateway {
	/**
	 * 按编码和分页参数查询资产。
	 */
	PageResult<Asset> page(String code, int pageNum, int pageSize, @Nullable String orderBy,
			@Nullable String orderDirection);

	default PageResult<Asset> page(String code, int pageNum, int pageSize) {
		return page(code, pageNum, pageSize, null, null);
	}

	/**
	 * 按主键查询资产；不存在时返回空。
	 */
	Optional<Asset> find(long id);

	/**
	 * 插入新资产。
	 */
	void insert(Asset value);

	/**
	 * 更新资产的已提交字段。
	 */
	void update(Asset value, Set<String> submitted);

	/**
	 * 按主键删除资产。
	 */
	void delete(long id);
}
