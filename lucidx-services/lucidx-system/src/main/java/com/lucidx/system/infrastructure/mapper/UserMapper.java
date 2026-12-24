package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.tenant.TenantIgnore;
import com.lucidx.system.domain.gateway.UserGateway.PageItem;
import com.lucidx.system.infrastructure.dataobject.UserAuthRow;
import com.lucidx.system.infrastructure.dataobject.UserDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jspecify.annotations.Nullable;

/**
 * 用户表 Mapper。
 *
 * <p>普通 CRUD 走 {@link BaseMapper}，租户拦截器自动补 {@code tenant_id}。
 * 只有认证链路的两条查询显式跨租户——它们来自没有租户上下文的内部调用，
 * 所以必须标 {@link TenantIgnore}，否则会被拦截器抛 {@code TENANT_REQUIRED}。</p>
 *
 * <p>删除为物理删除，手写 SQL 不再需要额外过滤删除标记。</p>
 */
public interface UserMapper extends BaseMapper<UserDO> {

	@Select("""
		<script>
		SELECT u.id, u.username, u.nickname, u.email, u.mobile, u.status, t.tenant_code, t.tenant_name
		FROM lx_sys_user u JOIN lx_sys_tenant t ON t.id = u.tenant_id
		<where>
			<if test="keyword != null">
				AND (lower(u.username) LIKE lower(#{keyword}) OR lower(u.nickname) LIKE lower(#{keyword})
					<if test="overview">
						OR lower(t.tenant_code) LIKE lower(#{keyword})
						OR lower(t.tenant_name) LIKE lower(#{keyword})
					</if>
				)
			</if>
			<if test="status != null">AND u.status = #{status}</if>
		</where>
		<choose>
			<when test="orderBy == 'username'">
				ORDER BY lower(u.username) <if test="descending">DESC</if><if test="!descending">ASC</if>, u.id ASC
			</when>
			<when test="orderBy == 'nickname'">
				ORDER BY lower(u.nickname) <if test="descending">DESC</if><if test="!descending">ASC</if>, u.id ASC
			</when>
			<when test="orderBy == 'status'">
				ORDER BY u.status <if test="descending">DESC</if><if test="!descending">ASC</if>, u.id ASC
			</when>
			<when test="orderBy == 'created_at'">
				ORDER BY u.created_at <if test="descending">DESC</if><if test="!descending">ASC</if>, u.id ASC
			</when>
			<when test="orderBy == 'tenant_code'">
				ORDER BY lower(t.tenant_code) <if test="descending">DESC</if><if test="!descending">ASC</if>, u.id ASC
			</when>
			<when test="orderBy == 'tenant_name'">
				ORDER BY lower(t.tenant_name) <if test="descending">DESC</if><if test="!descending">ASC</if>, u.id ASC
			</when>
			<otherwise>ORDER BY u.created_at DESC, u.id DESC</otherwise>
		</choose>
		</script>
		""")
	List<PageItem> managementPage(Page<PageItem> page, @Param("keyword") @Nullable String keyword,
			@Param("status") @Nullable String status, @Param("overview") boolean overview,
			@Param("orderBy") @Nullable String orderBy, @Param("descending") boolean descending);

	@Select("""
		<script>
		SELECT coalesce(max_users, 0) FROM lx_sys_tenant WHERE id = #{tenantId}
		<if test="lockLimit">FOR UPDATE</if>
		</script>
		""")
	@Nullable Integer accountLimit(@Param("tenantId") long tenantId, @Param("lockLimit") boolean lockLimit);

	@Select("select user_session_version from lx_sys_user where id = #{userId}")
	@Nullable Long selectUserSessionVersion(@Param("userId") long userId);

	@Update("update lx_sys_user set user_session_version = user_session_version + 1 where id = #{userId}")
	int bumpUserSessionVersion(@Param("userId") long userId);

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		select * from lx_sys_user
		where id = #{userId}
		\s\sand tenant_id = #{tenantId}
		limit 1
		""")
	UserDO selectByIdAndTenant(@Param("userId") long userId, @Param("tenantId") long tenantId);

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		select u.id as user_id, u.tenant_id, t.tenant_code, u.username, u.nickname,
		\s\s\s\s\s\s\su.password_hash, u.status
		from lx_sys_user u
		join lx_sys_tenant t on t.id = u.tenant_id
		where t.tenant_code = #{tenantCode}
		\s\sand u.username = #{username}
		limit 1
		""")
	UserAuthRow selectAuthByTenantCode(@Param("tenantCode") String tenantCode,
			@Param("username") String username);

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		select u.id as user_id, u.tenant_id, t.tenant_code, u.username, u.nickname,
		\s\s\s\s\s\s\su.password_hash, u.status
		from lx_sys_user u
		join lx_sys_tenant t on t.id = u.tenant_id
		where u.id = #{userId}
		limit 1
		""")
	UserAuthRow selectAuthById(@Param("userId") long userId);
}
