package com.lucidx.system.app.vo;
import java.util.List;

import com.lucidx.common.io.RowError;

/** 返回完整处理报告。有逐行错误时整批回滚，写入数为零。 */
public record AssetImportReport(
    int inserted,
    List<RowError> errors
) {
    public AssetImportReport {
        errors = List.copyOf(errors);
        if (inserted < 0 || (inserted > 0) != errors.isEmpty()) {
            throw new IllegalArgumentException("处理报告必须为全部写入或全部拒绝");
        }
    }
}
