package com.lucidx.system.domain.gateway;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.DictItem;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 字典项持久化端口。
 */
public interface DictItemGateway {

    Optional<DictItem> findById(long id);

    Optional<DictItem> findByTypeAndValue(String typeCode, String value);

    PageResult<DictItem> page(String typeCode, String keyword, String status,
                              int pageNum, int pageSize, String orderBy, String orderDirection);

    List<DictItem> list(String typeCode, String keyword, String status);

    List<DictItem> listActiveByType(String typeCode);

    long countByType(String typeCode);

    Map<String, Long> countByType();

    void insert(DictItem dictItem);

    void update(DictItem dictItem);

    void deleteById(long id);
}
