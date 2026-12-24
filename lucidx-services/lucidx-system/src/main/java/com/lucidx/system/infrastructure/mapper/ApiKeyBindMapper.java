package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.tenant.TenantIgnore;
import com.lucidx.system.domain.model.value.ApiKeySummary;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindDO;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindRefRow;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindRow;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jspecify.annotations.Nullable;

/**
 * API-Key 绑定 Mapper。
 *
 * <p>常规 CRUD 走 BaseMapper，租户拦截器自动补 tenant_id；
 * 仅 AppKey 全局唯一检查与定时对账是显式跨租户查询。</p>
 */
public interface ApiKeyBindMapper extends BaseMapper<ApiKeyBindDO> {

	@Select("""
		<script>
		select
		b.id, b.tenant_id, t.tenant_code, b.customer_code, b.customer_name, b.customer_type,
		b.contact_person, b.contact_phone, b.contact_email, b.region, b.app_key, b.user_id,
		u.username as bind_username, u.nickname as bind_nickname, b.bind_status, b.bind_time,
		b.unbind_time, b.bind_by, b.status, b.sync_status, b.sync_message, b.last_sync_at,
		b.remark, b.ext_json::text as ext_json,
		(select count(*) from apisix_ak_custom_routes r where r.bind_id = b.id) as authorized_route_count,
		b.version, b.created_at, b.updated_at
		from apisix_ak_custom_binds b
		join lx_sys_tenant t on t.id = b.tenant_id
		left join lx_sys_user u on u.id = b.user_id and u.tenant_id = b.tenant_id
		<where>
			<if test="id != null">and b.id = #{id}</if>
			<if test="keyword != null and keyword != ''">
			and (
				lower(b.customer_code) like lower(concat('%', #{keyword}, '%'))
				or lower(b.customer_name) like lower(concat('%', #{keyword}, '%'))
				or lower(b.app_key) like lower(concat('%', #{keyword}, '%'))
				or lower(b.contact_person) like lower(concat('%', #{keyword}, '%'))
			)
			</if>
			<if test="status != null">
			and b.status = #{status}
			</if>
			<if test="bindStatus != null">
			and b.bind_status = #{bindStatus}
			</if>
		</where>
		<choose>
			<when test="orderBy == 'customer_code'">
				order by lower(b.customer_code) <if test="descending">desc</if><if test="!descending">asc</if>, b.id asc
			</when>
			<when test="orderBy == 'customer_name'">
				order by lower(b.customer_name) <if test="descending">desc</if><if test="!descending">asc</if>, b.id asc
			</when>
			<when test="orderBy == 'app_key'">
				order by lower(b.app_key) <if test="descending">desc</if><if test="!descending">asc</if>, b.id asc
			</when>
			<when test="orderBy == 'status'">
				order by b.status <if test="descending">desc</if><if test="!descending">asc</if>, b.id asc
			</when>
			<when test="orderBy == 'bind_status'">
				order by b.bind_status <if test="descending">desc</if><if test="!descending">asc</if>, b.id asc
			</when>
			<when test="orderBy == 'contact_person'">
				order by lower(b.contact_person)
				<if test="descending">desc</if><if test="!descending">asc</if>, b.id asc
			</when>
			<when test="orderBy == 'tenant_code'">
				order by lower(t.tenant_code) <if test="descending">desc</if><if test="!descending">asc</if>, b.id asc
			</when>
			<when test="orderBy == 'created_at'">
				order by b.created_at <if test="descending">desc</if><if test="!descending">asc</if>, b.id asc
			</when>
			<when test="orderBy == 'updated_at'">
				order by b.updated_at <if test="descending">desc</if><if test="!descending">asc</if>, b.id asc
			</when>
			<otherwise>order by b.updated_at desc, b.id desc</otherwise>
		</choose>
		</script>
		""")
	IPage<ApiKeySummary> selectBindPage(Page<ApiKeySummary> page, @Param("id") @Nullable Long id,
			@Param("keyword") @Nullable String keyword, @Param("status") @Nullable Integer status,
			@Param("bindStatus") @Nullable Integer bindStatus, @Param("orderBy") @Nullable String orderBy,
			@Param("descending") boolean descending);

	@Select("""
		select
		b.id, b.tenant_id, t.tenant_code, b.customer_code, b.customer_name, b.customer_type,
		b.contact_person, b.contact_phone, b.contact_email, b.region, b.app_key, b.secret_key,
		b.user_id, b.bind_status, b.bind_time, b.unbind_time, b.bind_by, b.status,
		b.sync_status, b.sync_message, b.last_sync_at, b.remark, b.ext_json::text as ext_json,
		b.created_by, b.created_at, b.updated_by, b.updated_at, b.version
		from apisix_ak_custom_binds b
		join lx_sys_tenant t on t.id = b.tenant_id
		where b.id = #{id}
		limit 1
		""")
	ApiKeyBindRow selectBindRowById(@Param("id") long id);

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		select
		b.id, b.tenant_id, t.tenant_code, b.customer_code, b.customer_name, b.customer_type,
		b.contact_person, b.contact_phone, b.contact_email, b.region, b.app_key, b.secret_key,
		b.user_id, b.bind_status, b.bind_time, b.unbind_time, b.bind_by, b.status,
		b.sync_status, b.sync_message, b.last_sync_at, b.remark, b.ext_json::text as ext_json,
		b.created_by, b.created_at, b.updated_by, b.updated_at, b.version
		from apisix_ak_custom_binds b
		join lx_sys_tenant t on t.id = b.tenant_id
		where b.app_key = #{appKey}
		limit 1
		""")
	ApiKeyBindRow selectBindRowByAppKey(@Param("appKey") String appKey);

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		select count(*)
		from apisix_ak_custom_binds
		where app_key = #{appKey}
		""")
	long countByAppKeyIncludingDeleted(@Param("appKey") String appKey);

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		select b.id, b.tenant_id, t.tenant_code
			from apisix_ak_custom_binds b
			join lx_sys_tenant t on t.id = b.tenant_id
			where b.id > #{afterId}
			and (#{userId} = 0 or b.user_id = #{userId})
			and (#{tenantId} = 0 or b.tenant_id = #{tenantId})
			order by b.id
			limit 100
		""")
	List<ApiKeyBindRefRow> references(@Param("userId") long userId,
			@Param("tenantId") long tenantId, @Param("afterId") long afterId);

	// 仅跨租户领取标识，读取密文和写入进度均须重新进入目标租户。
	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		select b.id, b.tenant_id, t.tenant_code
			from apisix_ak_custom_binds b
			join lx_sys_tenant t on t.id = b.tenant_id
			where (b.last_sync_at is null
				or b.last_sync_at < statement_timestamp() - #{intervalMillis} * interval '1 millisecond')
			and (b.sync_until is null or b.sync_until <= statement_timestamp())
			order by b.last_sync_at nulls first, b.id
			limit 1 for update of b skip locked
		""")
	@Nullable ApiKeyBindRefRow lockDue(@Param("intervalMillis") long intervalMillis);

	@Update("""
		update apisix_ak_custom_binds
			set sync_owner = #{owner}, sync_until = statement_timestamp() + interval '90 seconds',
				sync_action = case
					when #{action} = 'RESUME' then sync_action
					when #{action} = 'LABELS' and sync_action = 'CREDENTIAL' then 'CREDENTIAL'
					else #{action} end,
				sync_status = case when #{action} = 'RESUME' then sync_status else 'PENDING' end,
				last_sync_at = case when #{action} = 'RESUME' then last_sync_at else null end,
				sync_message = null, sync_dirty = false
			where id = #{id}
			and (sync_until is null or sync_until <= statement_timestamp())
			and (sync_action <> 'DELETE' or #{action} in ('RESUME', 'DELETE'))
		""")
	int claim(@Param("id") long id, @Param("owner") String owner, @Param("action") String action);

	@Select("""
		select sync_action from apisix_ak_custom_binds
			where id = #{id} and sync_owner = #{owner} and sync_until > statement_timestamp()
		""")
	@Nullable String ownedAction(@Param("id") long id, @Param("owner") String owner);

	@Update("""
		update apisix_ak_custom_binds
			set sync_dirty = true, sync_status = 'PENDING', last_sync_at = null
			where id = #{id}
		""")
	int invalidate(@Param("id") long id);

	@Update("""
		update apisix_ak_custom_binds
			set sync_status = case when not #{delivered} then 'FAILED'
									when sync_dirty then 'PENDING' else 'SYNCED' end,
				sync_message = case when #{delivered} then null else 'APISIX 同步失败，等待对账' end,
				last_sync_at = case when sync_dirty and #{delivered} then null else statement_timestamp() end,
				sync_action = case when #{delivered} then 'LABELS' else sync_action end,
				sync_owner = null, sync_until = null, sync_dirty = false
			where id = #{id} and sync_owner = #{owner} and sync_until > statement_timestamp()
		""")
	int settle(@Param("id") long id, @Param("owner") String owner, @Param("delivered") boolean delivered);

	@Update("""
		update apisix_ak_custom_binds
			set secret_key = #{newCipher}, version = version + 1
		where id = #{id}
			and version = #{expectedVersion}
			and secret_key = #{expectedCipher}
			and (sync_until is null or sync_until <= statement_timestamp())
			and sync_action <> 'DELETE'
		""")
	int updateSecretCipher(@Param("id") long id, @Param("expectedVersion") long expectedVersion,
		@Param("expectedCipher") String expectedCipher, @Param("newCipher") String newCipher);

}
