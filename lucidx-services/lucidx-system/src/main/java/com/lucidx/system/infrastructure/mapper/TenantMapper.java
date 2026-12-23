package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.common.tenant.TenantIgnore;
import com.lucidx.system.domain.gateway.TenantGateway.AccessSnapshot;
import com.lucidx.system.domain.gateway.TenantGateway.Usage;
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

	@Select("select id from lx_sys_tenant where id = #{tenantId} for update")
	@Nullable Long lockPermissions(@Param("tenantId") long tenantId);

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		<script>
		SELECT t.id AS tenant_id, count(u.id) AS used_accounts, t.updated_at, t.session_version
		FROM lx_sys_tenant t LEFT JOIN lx_sys_user u ON u.tenant_id = t.id
		WHERE t.id IN
		<foreach collection="ids" item="id" open="(" close=")" separator=",">#{id}</foreach>
		GROUP BY t.id, t.updated_at, t.session_version
		</script>
		""")
	List<Usage> usage(@Param("ids") List<Long> ids);

	/** 只核对平台管理关系和待处理任务，不读取按用户数据范围保护的业务记录。 */
	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		SELECT '用户账号' WHERE EXISTS (SELECT 1 FROM lx_sys_user WHERE tenant_id = #{id})
		UNION ALL SELECT '角色' WHERE EXISTS (SELECT 1 FROM lx_sys_role WHERE tenant_id = #{id})
		UNION ALL SELECT '企业身份' WHERE EXISTS (SELECT 1 FROM lx_sys_oidc_binding WHERE tenant_id = #{id})
		UNION ALL SELECT 'API Key' WHERE EXISTS (SELECT 1 FROM apisix_ak_custom_binds WHERE tenant_id = #{id})
		UNION ALL SELECT '开通记录' WHERE EXISTS (
			SELECT 1 FROM lx_tenant_provisioning WHERE provisioned_tenant_id = #{id})
		UNION ALL SELECT '文件清理任务' WHERE EXISTS (SELECT 1 FROM lx_file_cleanup WHERE tenant_id = #{id})
		UNION ALL SELECT '待投递通知' WHERE EXISTS (
			SELECT 1 FROM lx_notify_outbox WHERE tenant_id = #{id} AND state IN ('READY', 'SENDING'))
		""")
	List<String> dependencies(@Param("id") long id);
}
