package com.lucidx.system.app.service;
import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.io.RowError;

/**
 * 先让导入事务整体回滚，再由适配层返回只含行号和固定消息的校验报告。
 */
public final class AssetImportRejected extends ServiceException {
    private static final long serialVersionUID = 1L;

    private final List<RowError> errors;

    AssetImportRejected(List<RowError> errors, Throwable cause) {
        super(ErrorCode.PARAM_INVALID, "资产导入失败，整批未写入", cause);
        this.errors = List.copyOf(errors);
    }

    public List<RowError> errors() {
        return errors;
    }
}
