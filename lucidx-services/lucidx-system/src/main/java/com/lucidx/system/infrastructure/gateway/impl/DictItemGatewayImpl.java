package com.lucidx.system.infrastructure.gateway.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.infrastructure.dataobject.DictItemDO;
import com.lucidx.system.infrastructure.mapper.DictItemMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 字典项持久化适配器。全局表，无租户列。
 */
@Component
public class DictItemGatewayImpl implements DictItemGateway {

    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "sort_no", "sort_no",
            "label", "label",
            "value", "value",
            "status", "status",
            "created_at", "created_at");

    private final DictItemMapper dictItemMapper;

    public DictItemGatewayImpl(DictItemMapper dictItemMapper) {
        this.dictItemMapper = dictItemMapper;
    }

    @Override
    public Optional<DictItem> findById(long id) {
        return Optional.ofNullable(dictItemMapper.selectById(id)).map(DictItemConverter::toDomain);
    }

    @Override
    public Optional<DictItem> findByTypeAndValue(String typeCode, String value) {
        return Optional.ofNullable(dictItemMapper.selectOne(Wrappers.<DictItemDO>lambdaQuery()
                .eq(DictItemDO::getTypeCode, typeCode)
                .eq(DictItemDO::getValue, value)
                .last("limit 1"))).map(DictItemConverter::toDomain);
    }

    @Override
    public PageResult<DictItem> page(String typeCode, String keyword, String status,
                                    int pageNum, int pageSize, String orderBy, String orderDirection) {
        LambdaQueryWrapper<DictItemDO> wrapper = baseQuery(typeCode, keyword, status);
        applyOrder(wrapper, orderBy, orderDirection);
        Page<DictItemDO> page = dictItemMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<DictItem> records = page.getRecords().stream().map(DictItemConverter::toDomain).toList();
        return PageResult.of(records, page.getTotal(), pageNum, pageSize);
    }

    @Override
    public List<DictItem> list(String typeCode, String keyword, String status) {
        LambdaQueryWrapper<DictItemDO> wrapper = baseQuery(typeCode, keyword, status);
        applyOrder(wrapper, "sort_no", "ASC");
        return dictItemMapper.selectList(wrapper).stream().map(DictItemConverter::toDomain).toList();
    }

    @Override
    public List<DictItem> listActiveByType(String typeCode) {
        return dictItemMapper.selectList(Wrappers.<DictItemDO>lambdaQuery()
                        .eq(DictItemDO::getTypeCode, typeCode)
                        .eq(DictItemDO::getStatus, "ACTIVE")
                        .orderByAsc(DictItemDO::getSortNo)
                        .orderByAsc(DictItemDO::getId)).stream()
                .map(DictItemConverter::toDomain)
                .toList();
    }

    @Override
    public long countByType(String typeCode) {
        return dictItemMapper.selectCount(Wrappers.<DictItemDO>lambdaQuery()
                .eq(DictItemDO::getTypeCode, typeCode));
    }

    @Override
    public Map<String, Long> countByType() {
        QueryWrapper<DictItemDO> wrapper = new QueryWrapper<>();
        wrapper.select("type_code", "count(*) as item_count").groupBy("type_code");
        List<Map<String, Object>> rows = dictItemMapper.selectMaps(wrapper);
        Map<String, Long> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Object code = firstPresent(row, "type_code", "TYPECODE", "typeCode");
            Object count = firstPresent(row, "item_count", "ITEMCOUNT", "itemCount");
            if (code != null && count instanceof Number number) {
                result.put(String.valueOf(code), number.longValue());
            }
        }
        return result;
    }

    @Override
    public void insert(DictItem dictItem) {
        try {
            dictItemMapper.insert(DictItemConverter.toDataObject(dictItem));
        } catch (DuplicateKeyException e) {
            throw new ServiceException(ErrorCode.CONFLICT,
                    "字典项值已存在: " + dictItem.getTypeCode() + "=" + dictItem.getValue());
        }
    }

    @Override
    public void update(DictItem dictItem) {
        DictItemDO patch = new DictItemDO();
        int rows = dictItemMapper.update(patch, Wrappers.<DictItemDO>lambdaUpdate()
                .eq(DictItemDO::getId, dictItem.getId())
                .set(DictItemDO::getLabel, dictItem.getLabel())
                .set(DictItemDO::getValue, dictItem.getValue())
                .set(DictItemDO::getSortNo, dictItem.getSortNo())
                .set(DictItemDO::getStatus, dictItem.getStatus())
                .set(DictItemDO::getRemark, dictItem.getRemark()));
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "字典项不存在或已删除: " + dictItem.getId());
        }
    }

    @Override
    public void deleteById(long id) {
        int rows = dictItemMapper.deleteById(id);
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "字典项不存在或已删除: " + id);
        }
    }

    private LambdaQueryWrapper<DictItemDO> baseQuery(String typeCode, String keyword, String status) {
        return Wrappers.<DictItemDO>lambdaQuery()
                .eq(typeCode != null && !typeCode.isBlank(), DictItemDO::getTypeCode, typeCode)
                .and(keyword != null && !keyword.isBlank(), wrapper -> wrapper
                        .apply("lower(label) like lower({0})", "%" + keyword + "%")
                        .or()
                        .apply("lower(value) like lower({0})", "%" + keyword + "%"))
                .eq(status != null && !status.isBlank(), DictItemDO::getStatus, status);
    }

    private void applyOrder(LambdaQueryWrapper<DictItemDO> wrapper, String orderBy, String orderDirection) {
        String column = SORT_COLUMNS.get(orderBy == null ? "" : orderBy.trim().toLowerCase());
        boolean desc = "DESC".equalsIgnoreCase(orderDirection);
        if (column == null) {
            wrapper.orderByAsc(DictItemDO::getSortNo).orderByAsc(DictItemDO::getId);
            return;
        }
        switch (column) {
            case "label" -> order(wrapper, desc, DictItemDO::getLabel);
            case "value" -> order(wrapper, desc, DictItemDO::getValue);
            case "status" -> order(wrapper, desc, DictItemDO::getStatus);
            case "created_at" -> order(wrapper, desc, DictItemDO::getCreatedAt);
            default -> order(wrapper, desc, DictItemDO::getSortNo);
        }
        wrapper.orderByAsc(DictItemDO::getId);
    }

    private void order(LambdaQueryWrapper<DictItemDO> wrapper, boolean desc,
                       com.baomidou.mybatisplus.core.toolkit.support.SFunction<DictItemDO, ?> column) {
        if (desc) {
            wrapper.orderByDesc(column);
        } else {
            wrapper.orderByAsc(column);
        }
    }

    private Object firstPresent(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            if (row.containsKey(key)) {
                return row.get(key);
            }
        }
        return null;
    }
}

