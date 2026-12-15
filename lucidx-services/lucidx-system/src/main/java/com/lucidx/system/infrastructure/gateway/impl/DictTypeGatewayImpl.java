package com.lucidx.system.infrastructure.gateway.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictType;
import com.lucidx.system.infrastructure.dataobject.DictTypeDO;
import com.lucidx.system.infrastructure.mapper.DictTypeMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 字典类型持久化适配器。全局表，无租户列。
 */
@Component
public class DictTypeGatewayImpl implements DictTypeGateway {

    private final DictTypeMapper dictTypeMapper;

    public DictTypeGatewayImpl(DictTypeMapper dictTypeMapper) {
        this.dictTypeMapper = dictTypeMapper;
    }

    @Override
    public Optional<DictType> findById(long id) {
        return Optional.ofNullable(dictTypeMapper.selectById(id)).map(DictTypeConverter::toDomain);
    }

    @Override
    public Optional<DictType> findByCode(String typeCode) {
        if (typeCode == null || typeCode.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(dictTypeMapper.selectOne(Wrappers.<DictTypeDO>lambdaQuery()
                .eq(DictTypeDO::getTypeCode, typeCode)
                .last("limit 1"))).map(DictTypeConverter::toDomain);
    }

    @Override
    public boolean existsByCode(String typeCode) {
        return dictTypeMapper.exists(Wrappers.<DictTypeDO>lambdaQuery()
                .eq(DictTypeDO::getTypeCode, typeCode));
    }

    @Override
    public List<DictType> list(String keyword, String status) {
        return dictTypeMapper.selectList(Wrappers.<DictTypeDO>lambdaQuery()
                .and(keyword != null && !keyword.isBlank(), wrapper -> wrapper
                        .apply("lower(type_code) like lower({0})", "%" + keyword + "%")
                        .or()
                        .apply("lower(type_name) like lower({0})", "%" + keyword + "%"))
                .eq(status != null && !status.isBlank(), DictTypeDO::getStatus, status)
                .orderByAsc(DictTypeDO::getTypeCode)).stream()
                .map(DictTypeConverter::toDomain)
                .toList();
    }

    @Override
    public void insert(DictType dictType) {
        try {
            dictTypeMapper.insert(DictTypeConverter.toDataObject(dictType));
        } catch (DuplicateKeyException e) {
            throw new ServiceException(ErrorCode.CONFLICT, "字典类型编码已存在: " + dictType.getTypeCode());
        }
    }

    @Override
    public void update(DictType dictType) {
        DictTypeDO patch = new DictTypeDO();
        int rows = dictTypeMapper.update(patch, Wrappers.<DictTypeDO>lambdaUpdate()
                .eq(DictTypeDO::getId, dictType.getId())
                .set(DictTypeDO::getTypeName, dictType.getTypeName())
                .set(DictTypeDO::getDescription, dictType.getDescription())
                .set(DictTypeDO::getStatus, dictType.getStatus()));
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在或已删除: " + dictType.getId());
        }
    }

    @Override
    public void deleteById(long id) {
        int rows = dictTypeMapper.deleteById(id);
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在或已删除: " + id);
        }
    }
}

