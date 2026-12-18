package com.lucidx.common.tenant;

/**
 * 租户隔离模式。
 *
 * <p>v0.1 只实现 {@link #ROW}；SCHEMA / DATASOURCE 先留枚举值与 SPI 接口，
 * 等出现真实大客户需求再落地，避免过早引入 dynamic-datasource 与按租户 DDL 的复杂度。</p>
 */
public enum IsolationMode {

    /**
     * 行级隔离：所有租户同库同表，靠 tenant_id 过滤（v0.1 默认）
     */
    ROW,

    /**
     * Schema 级隔离：每租户一套 DDL，全局表放 public
     */
    SCHEMA,

    /**
     * 库级隔离：每租户独立数据源
     */
    DATASOURCE;

    public static IsolationMode fromCode(String code) {
        if (code == null || code.isBlank()) {
            return ROW;
        }
        for (IsolationMode mode : values()) {
            if (mode.name().equalsIgnoreCase(code.trim())) {
                return mode;
            }
        }
        throw new IllegalArgumentException("未知的隔离模式: " + code);
    }
}
