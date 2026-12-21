package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.assembler.DictItemAssembler;
import com.lucidx.system.app.dto.DictPageQuery;
import com.lucidx.system.app.service.DictItemQueryService;
import com.lucidx.system.app.vo.DictItemVO;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.domain.model.entity.DictType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 字典项读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class DictItemQueryServiceImpl implements DictItemQueryService {

    private final DictItemGateway dictItemGateway;
    private final DictTypeGateway dictTypeGateway;

    public DictItemQueryServiceImpl(DictItemGateway dictItemGateway, DictTypeGateway dictTypeGateway) {
        this.dictItemGateway = dictItemGateway;
        this.dictTypeGateway = dictTypeGateway;
    }

    @Override
    public PageResult<DictItemVO> page(DictPageQuery query) {
        PageResult<DictItem> result = dictItemGateway.page(query.getTypeCode(), query.getKeyword(),
            query.getStatus(), query.getPageNum(), query.getPageSize(),
            query.getOrderBy(), query.getOrderDirection());
        Map<String, Boolean> systemFlags = systemFlags();
        List<DictItemVO> records = result.records().stream()
            .map(item -> DictItemAssembler.toVO(item, systemFlags.getOrDefault(item.getTypeCode(), false)))
            .toList();
        return PageResult.of(records, result.total(), result.pageNum(), result.pageSize());
    }

    @Override
    public DictItemVO detail(long id) {
        DictItem dictItem = dictItemGateway.findById(id)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典项不存在: " + id));
        DictType type = requireType(dictItem.getTypeCode());
        return DictItemAssembler.toVO(dictItem, type.isSystemFlag());
    }

    @Override
    public List<DictItemVO> items(String typeCode) {
        DictType type = requireType(typeCode);
        if (!type.active()) {
            return List.of();
        }
        Map<String, Boolean> systemFlags = systemFlags();
        return dictItemGateway.listActiveByType(typeCode).stream()
            .map(item -> DictItemAssembler.toVO(item, systemFlags.getOrDefault(typeCode, false)))
            .toList();
    }

    @Override
    @Transactional // 导出需要在同一事务写审计 outbox，覆盖类级只读声明。
    @com.lucidx.common.audit.Audited(operation = "system:dict:export", targetType = "DICT_EXPORT", targetIndex = -1)
    public List<DictItemVO> listForExport(String typeCode, String keyword, String status) {
        Map<String, Boolean> systemFlags = systemFlags();
        return dictItemGateway.list(typeCode, keyword, status).stream()
            .map(item -> DictItemAssembler.toVO(item, systemFlags.getOrDefault(item.getTypeCode(), false)))
            .toList();
    }

    private DictType requireType(String typeCode) {
        return dictTypeGateway.findByCode(typeCode)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在: " + typeCode));
    }

    private Map<String, Boolean> systemFlags() {
        Map<String, Boolean> result = new HashMap<>();
        for (DictType type : dictTypeGateway.list(null, null)) {
            result.put(type.getTypeCode(), type.isSystemFlag());
        }
        return result;
    }
}
