package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.service.DictImportService;
import com.lucidx.system.app.service.support.DictCsvCodec;
import com.lucidx.system.app.vo.DictImportErrorVO;
import com.lucidx.system.app.vo.DictImportResultVO;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.domain.model.entity.DictType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 字典 CSV 导入用例实现。
 *
 * <p>先完整校验并准备所有写入，只有零错误时才落库；事务保证数据库冲突等异常不会留下半份数据。</p>
 */
@Service
public class DictImportServiceImpl implements DictImportService {

    private final DictTypeGateway dictTypeGateway;
    private final DictItemGateway dictItemGateway;

    public DictImportServiceImpl(DictTypeGateway dictTypeGateway, DictItemGateway dictItemGateway) {
        this.dictTypeGateway = dictTypeGateway;
        this.dictItemGateway = dictItemGateway;
    }

    @Override
    @Transactional
    public DictImportResultVO importCsv(byte[] content, boolean upsert) {
        List<String[]> rows = DictCsvCodec.parse(content);
        DictImportResultVO result = new DictImportResultVO();
        result.setTotalRows(rows.size());

        List<PreparedRow> preparedRows = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        for (int index = 0; index < rows.size(); index++) {
            int rowNumber = index + 2;
            String[] row = rows.get(index);
            try {
                PreparedRow prepared = prepare(row, upsert, seenKeys);
                preparedRows.add(prepared);
            } catch (ServiceException e) {
                result.getErrors().add(new DictImportErrorVO(rowNumber, e.getMessage()));
            }
        }

        if (!result.getErrors().isEmpty()) {
            result.setFailureCount(result.getErrors().size());
            return result;
        }

        for (PreparedRow prepared : preparedRows) {
            if (prepared.existing()) {
                dictItemGateway.update(prepared.target());
                result.setUpdateCount(result.getUpdateCount() + 1);
            } else {
                dictItemGateway.insert(prepared.target());
                result.setSuccessCount(result.getSuccessCount() + 1);
            }
        }
        return result;
    }

    private PreparedRow prepare(String[] row, boolean upsert, Set<String> seenKeys) {
        String typeCode = trim(row[0]);
        String label = trim(row[1]);
        String value = trim(row[2]);
        String sortText = trim(row[3]);
        String status = trim(row[4]);
        String remark = trim(row[5]);

        DictType type = dictTypeGateway.findByCode(typeCode)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在: " + typeCode));
        String key = typeCode + "\u0000" + value;
        if (!seenKeys.add(key)) {
            throw new ServiceException(ErrorCode.CONFLICT, "文件内字典项值重复: " + typeCode + "=" + value);
        }

        int sortNo;
        try {
            sortNo = sortText.isEmpty() ? 0 : Integer.parseInt(sortText);
        } catch (NumberFormatException e) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "排序必须是整数");
        }
        String normalizedStatus = status.isEmpty() ? LxConstants.STATUS_ACTIVE : status.toUpperCase();
        if (!LxConstants.STATUS_ACTIVE.equals(normalizedStatus)
                && !LxConstants.STATUS_DISABLED.equals(normalizedStatus)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "状态只能是 ACTIVE 或 DISABLED");
        }

        DictItem existing = dictItemGateway.findByTypeAndValue(typeCode, value).orElse(null);
        if (existing != null && !upsert) {
            throw new ServiceException(ErrorCode.CONFLICT, "字典项值已存在: " + typeCode + "=" + value);
        }

        DictItem target;
        if (existing != null) {
            target = existing.update(label, value, sortNo, remark, type.isSystemFlag())
                    .changeStatus(normalizedStatus);
        } else {
            target = DictItem.create(IdGenerator.nextId(), typeCode, label, value, sortNo, remark)
                    .changeStatus(normalizedStatus);
        }
        return new PreparedRow(existing != null, target);
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private record PreparedRow(boolean existing, DictItem target) {
    }
}
