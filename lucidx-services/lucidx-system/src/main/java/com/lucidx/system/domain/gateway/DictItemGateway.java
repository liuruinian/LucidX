package com.lucidx.system.domain.gateway;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.DictItem;

/**
 * 字典项持久化端口。
 */
public interface DictItemGateway {

	Optional<DictItem> findById(long id);

	Optional<DictItem> findByTypeAndValue(String typeCode, String value);

	List<DictItem> lockByIds(List<Long> ids);

	List<DictItem> lockByKeys(List<Key> keys);

	PageResult<DictItem> page(String typeCode, String keyword, String status,
			int pageNum, int pageSize, String orderBy, String orderDirection);

	List<DictItem> exportRows(String typeCode, String keyword, String status, List<Long> ids,
			String orderBy, String direction);

	List<DictItem> listActiveByType(String typeCode);

	long countByType(String typeCode);

	Map<String, Long> countByType();

	void insert(DictItem dictItem);

	void update(DictItem dictItem);

	void deleteById(long id);

	void deleteItems(List<Long> ids);

	void changeStatus(List<Long> ids, String status);

	void importItems(List<DictItem> inserts, List<DictItem> updates);

	record Key(String typeCode, String value) {
	}
}
