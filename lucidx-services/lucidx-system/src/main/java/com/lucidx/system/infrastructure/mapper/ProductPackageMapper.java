package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.system.domain.gateway.ProductPackageGateway.BindingCount;
import com.lucidx.system.domain.gateway.ProductPackageGateway.Subscriber;
import com.lucidx.system.infrastructure.dataobject.ProductPackageDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jspecify.annotations.Nullable;

/**
 * 产品包表 Mapper（全局表，在忽略清单中）。
 */
public interface ProductPackageMapper extends BaseMapper<ProductPackageDO> {

	@Select("""
		<script>
		SELECT package_id, count(*) AS total FROM lx_sys_tenant WHERE package_id IN
		<foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
		GROUP BY package_id
		</script>
		""")
	List<BindingCount> counts(@Param("ids") List<Long> ids);

	@Select("""
		<script>
		SELECT id AS tenant_id, tenant_code, tenant_name, status FROM lx_sys_tenant
		WHERE package_id = #{packageId}
		<if test="keyword != null">
			AND (lower(tenant_code) LIKE lower(#{keyword}) OR lower(tenant_name) LIKE lower(#{keyword}))
		</if>
		ORDER BY tenant_code, id
		</script>
		""")
	List<Subscriber> subscribers(Page<Subscriber> page, @Param("packageId") long packageId,
			@Param("keyword") @Nullable String keyword);

	@Select("""
		<script>
		SELECT id FROM lx_sys_tenant WHERE package_id = #{packageId} AND id > #{after}
		ORDER BY id LIMIT #{size}
		<if test="lock">FOR UPDATE</if>
		</script>
		""")
	List<Long> subscriberBatch(@Param("packageId") long packageId, @Param("after") long after,
			@Param("size") int size, @Param("lock") boolean lock);
}
