package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.dto.DictTypeCreateCmd;
import com.lucidx.system.app.dto.DictTypeUpdateCmd;
import com.lucidx.system.app.service.DictTypeCommandService;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字典类型写用例实现。
 */
@Service
public class DictTypeCommandServiceImpl implements DictTypeCommandService {

    private final DictTypeGateway dictTypeGateway;
    private final DictItemGateway dictItemGateway;

    public DictTypeCommandServiceImpl(DictTypeGateway dictTypeGateway, DictItemGateway dictItemGateway) {
        this.dictTypeGateway = dictTypeGateway;
        this.dictItemGateway = dictItemGateway;
    }

    @Override
    @Transactional
    public long create(DictTypeCreateCmd cmd) {
        if (dictTypeGateway.existsByCode(cmd.getTypeCode())) {
            throw new ServiceException(ErrorCode.CONFLICT, "字典类型编码已存在: " + cmd.getTypeCode());
        }
        DictType dictType = DictType.create(IdGenerator.nextId(), cmd.getTypeCode(),
                cmd.getTypeName(), cmd.getDescription());
        dictTypeGateway.insert(dictType);
        return dictType.getId();
    }

    @Override
    @Transactional
    public void update(DictTypeUpdateCmd cmd) {
        DictType current = require(cmd.getId());
        DictType updated = current.updateProfile(cmd.getTypeName(), cmd.getDescription());
        if (cmd.getStatus() != null && !cmd.getStatus().isBlank()) {
            updated = updated.changeStatus(cmd.getStatus());
        }
        dictTypeGateway.update(updated);
    }

    @Override
    @Transactional
    public void delete(long id) {
        DictType dictType = require(id);
        dictType.checkDeletable();
        if (dictItemGateway.countByType(dictType.getTypeCode()) > 0) {
            throw new ServiceException(ErrorCode.CONFLICT,
                    "字典类型下仍存在字典项，请先迁移或删除子项: " + dictType.getTypeCode());
        }
        dictTypeGateway.deleteById(id);
    }

    private DictType require(long id) {
        return dictTypeGateway.findById(id)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在: " + id));
    }
}
