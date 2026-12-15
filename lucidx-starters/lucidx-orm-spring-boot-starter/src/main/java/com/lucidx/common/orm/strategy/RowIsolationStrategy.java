package com.lucidx.common.orm.strategy;

import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.IsolationStrategy;
import com.lucidx.common.tenant.TenantDescriptor;

/**
 * 行级隔离策略（v0.1 唯一实现）：数据全部同库同表，靠 {@code tenant_id} 过滤。
 *
 * <p>绑定/清理都是空操作——行级隔离没有「切换物理落点」这个动作。
 * 保留 bean 的意义是让 {@code IsolationStrategy} 在容器里始终有且只有一个默认实现，
 * 将来接入 SCHEMA / DATASOURCE 时按 {@code mode()} 选中即可，调用方不用改。</p>
 */
public class RowIsolationStrategy implements IsolationStrategy {

    @Override
    public IsolationMode mode() {
        return IsolationMode.ROW;
    }

    @Override
    public void bind(TenantDescriptor tenant) {
        // 行级隔离不需要切换 schema 或数据源
    }

    @Override
    public void clear() {
        // 同上
    }

    @Override
    public String resolveSchema(TenantDescriptor tenant) {
        return null;
    }

    @Override
    public String resolveDataSourceKey(TenantDescriptor tenant) {
        return null;
    }
}
