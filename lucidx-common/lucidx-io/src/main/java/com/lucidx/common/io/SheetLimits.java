package com.lucidx.common.io;
/**
 * 表头也计入行数。对业务配额设置绝对上限，避免配置错误使容器耗尽内存或临时磁盘。
 */
public record SheetLimits(
    int maxBytes,
    int maxRows,
    int maxColumns,
    int maxChars
) {
    public SheetLimits {
        if (maxBytes < 1 || maxBytes > 32 * 1024 * 1024 || maxRows < 1 || maxRows > 100_000
            || maxColumns < 1 || maxColumns > 256 || maxChars < 1 || maxChars > 32_767) {
            throw new IllegalArgumentException("表格限额超出允许范围");
        }
    }
}
