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
		SELECT id, role_code, role_name, data_scope, protected AS protected_role,
				status, COUNT(*) OVER () AS row_total
			FROM lx_sys_role
		<where>
			<if test="keyword != null">
				AND (lower(role_code) LIKE lower(#{keyword})
						OR lower(role_name) LIKE lower(#{keyword}))
			</if>
			<if test="status != null">
				AND status = #{status}
			</if>
		</where>
		ORDER BY created_at DESC, id DESC
		</script>
		""")
	List<RolePageRow> selectPageWithTotal(Page<RolePageRow> page,
			@Param("keyword") @Nullable String keyword, @Param("status") @Nullable String status);

}
