package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.infrastructure.dataobject.TenantDO;

/**
 * 租户表 Mapper。
 *
 * <p>只用 {@link BaseMapper}：{@code lx_sys_tenant} 已在 {@code lucidx.tenant.ignore-tables} 里，
 * 租户拦截器不会给它拼 {@code tenant_id}，所以不需要 {@code @TenantIgnore} 逐方法标注。
 * 反过来说，如果哪天有人把这张表从忽略清单里删掉，所有查询会立刻报列不存在——
 * 这正是 S2-8 表一致性自检要防的事。</p>
 */
public interface TenantMapper extends BaseMapper<TenantDO> {
}
