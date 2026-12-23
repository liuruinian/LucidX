package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.system.infrastructure.dataobject.RoleDO;
import com.lucidx.system.infrastructure.dataobject.RolePageRow;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jspecify.annotations.Nullable;

/**
 * 角色表 Mapper。
 *
 * <p>资源树投影查询已移到 {@link ResourceMapper}（资源域自己负责自己的表）。</p>
 */
public interface RoleMapper extends BaseMapper<RoleDO> {

	@Select("""
		<script>
		SELECT r.id, r.role_code, r.role_name, r.data_scope, r.protected AS protected_role,
				r.status, t.tenant_code, t.tenant_name, COUNT(*) OVER () AS row_total
			FROM lx_sys_role r
			JOIN lx_sys_tenant t ON t.id = r.tenant_id
		<where>
			<if test="keyword != null">
				AND (lower(r.role_code) LIKE lower(#{keyword})
						OR lower(r.role_name) LIKE lower(#{keyword})
						<if test="overview">
							OR lower(t.tenant_code) LIKE lower(#{keyword})
							OR lower(t.tenant_name) LIKE lower(#{keyword})
						</if>
				)
			</if>
			<if test="status != null">
				AND r.status = #{status}
			</if>
		</where>
		ORDER BY r.created_at DESC, r.id DESC
		</script>
		""")
	List<RolePageRow> selectPageWithTotal(Page<RolePageRow> page,
			@Param("keyword") @Nullable String keyword, @Param("status") @Nullable String status,
			@Param("overview") boolean overview);

}
