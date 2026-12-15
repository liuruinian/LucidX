package com.lucidx.system.domain.gateway;

import com.lucidx.system.domain.model.entity.DictType;

import java.util.List;
import java.util.Optional;

/**
 * 字典类型持久化端口。
 */
public interface DictTypeGateway {

    Optional<DictType> findById(long id);

    Optional<DictType> findByCode(String typeCode);

    boolean existsByCode(String typeCode);

    List<DictType> list(String keyword, String status);

    void insert(DictType dictType);

    void update(DictType dictType);

    void deleteById(long id);
}
