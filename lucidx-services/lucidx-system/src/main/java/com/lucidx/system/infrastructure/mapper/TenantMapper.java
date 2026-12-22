package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.domain.gateway.TenantGateway.AccessSnapshot;
import com.lucidx.system.infrastructure.dataobject.TenantDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jspecify.annotations.Nullable;

/**
 * 租户表 Mapper。
 *
 * <p>{@code lx_sys_tenant} 已在 {@code lucidx.tenant.ignore-tables} 里，
 * 租户拦截器不会给它拼 {@code tenant_id}，所以不需要 {@code @TenantIgnore} 逐方法标注。
 * 反过来说，如果哪天有人把这张表从忽略清单里删掉，所有查询会立刻报列不存在——
 * 这正是 S2-8 表一致性自检要防的事。</p>
 */
public interface TenantMapper extends BaseMapper<TenantDO> {

	String ACCESS_FIELDS = """
		select id as tenant_id, tenant_code, tenant_name, tenant_type, isolation_mode,
			schema_name, ds_key, status, expire_at, session_version
		from lx_sys_tenant
		""";

	@Select(ACCESS_FIELDS + "where id = #{tenantId}")
	@Nullable AccessSnapshot selectAccess(@Param("tenantId") long tenantId);

	@Select(ACCESS_FIELDS + "where tenant_code = #{tenantCode}")
	@Nullable AccessSnapshot selectAccessByCode(@Param("tenantCode") String tenantCode);
}
