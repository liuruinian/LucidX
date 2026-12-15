package com.lucidx.system.app.service.impl;

import com.lucidx.system.app.assembler.DictTypeAssembler;
import com.lucidx.system.app.service.DictTypeQueryService;
import com.lucidx.system.app.vo.DictTypeVO;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * 字典类型读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class DictTypeQueryServiceImpl implements DictTypeQueryService {

    private final DictTypeGateway dictTypeGateway;
    private final DictItemGateway dictItemGateway;

    public DictTypeQueryServiceImpl(DictTypeGateway dictTypeGateway, DictItemGateway dictItemGateway) {
        this.dictTypeGateway = dictTypeGateway;
        this.dictItemGateway = dictItemGateway;
    }

    @Override
    public List<DictTypeVO> tree(String keyword, String status) {
        Map<String, Long> counts = dictItemGateway.countByType();
        return dictTypeGateway.list(keyword, status).stream()
                .map(type -> DictTypeAssembler.toVO(type, counts.getOrDefault(type.getTypeCode(), 0L)))
                .toList();
    }
}
