package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.dto.DictItemCreateCmd;
import com.lucidx.system.app.dto.DictItemUpdateCmd;
import com.lucidx.system.app.service.DictItemCommandService;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.domain.model.entity.DictType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * 字典项写用例实现。
 */
@Service
public class DictItemCommandServiceImpl implements DictItemCommandService {

    private final DictItemGateway dictItemGateway;
    private final DictTypeGateway dictTypeGateway;

    public DictItemCommandServiceImpl(DictItemGateway dictItemGateway, DictTypeGateway dictTypeGateway) {
        this.dictItemGateway = dictItemGateway;
        this.dictTypeGateway = dictTypeGateway;
    }

    @Override
    @Transactional
    public long create(DictItemCreateCmd cmd) {
        requireType(cmd.getTypeCode());
        if (dictItemGateway.findByTypeAndValue(cmd.getTypeCode(), cmd.getValue()).isPresent()) {
            throw new ServiceException(ErrorCode.CONFLICT,
                    "字典项值已存在: " + cmd.getTypeCode() + "=" + cmd.getValue());
        }
        DictItem dictItem = DictItem.create(IdGenerator.nextId(), cmd.getTypeCode(), cmd.getLabel(),
                cmd.getValue(), cmd.getSortNo(), cmd.getRemark());
        dictItemGateway.insert(dictItem);
        return dictItem.getId();
    }

    @Override
    @Transactional
    public void update(DictItemUpdateCmd cmd) {
        DictItem current = require(cmd.getId());
        DictType type = requireType(current.getTypeCode());
        dictItemGateway.findByTypeAndValue(current.getTypeCode(), cmd.getValue())
                .filter(existing -> !existing.getId().equals(current.getId()))
                .ifPresent(existing -> {
                    throw new ServiceException(ErrorCode.CONFLICT,
                            "字典项值已存在: " + current.getTypeCode() + "=" + cmd.getValue());
                });
        DictItem updated = current.update(cmd.getLabel(), cmd.getValue(), cmd.getSortNo(),
                cmd.getRemark(), type.isSystemFlag());
        if (cmd.getStatus() != null && !cmd.getStatus().isBlank()) {
            updated = updated.changeStatus(cmd.getStatus());
        }
        dictItemGateway.update(updated);
    }

    @Override
    @Transactional
    public void delete(long id) {
        DictItem dictItem = require(id);
        DictType type = requireType(dictItem.getTypeCode());
        dictItem.checkDeletable(type.isSystemFlag());
        dictItemGateway.deleteById(id);
    }

    @Override
    @Transactional
    public void changeStatus(List<Long> ids, String status) {
        for (Long id : distinct(ids)) {
            DictItem changed = require(id).changeStatus(status);
            dictItemGateway.update(changed);
        }
    }

    @Override
    @Transactional
    public void batchDelete(List<Long> ids) {
        for (Long id : distinct(ids)) {
            DictItem dictItem = require(id);
            DictType type = requireType(dictItem.getTypeCode());
            dictItem.checkDeletable(type.isSystemFlag());
            dictItemGateway.deleteById(id);
        }
    }

    private DictItem require(long id) {
        return dictItemGateway.findById(id)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典项不存在: " + id));
    }

    private DictType requireType(String typeCode) {
        return dictTypeGateway.findByCode(typeCode)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在: " + typeCode));
    }

    private List<Long> distinct(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "字典项主键不能为空");
        }
        return new LinkedHashSet<>(ids).stream().toList();
    }
}
