package com.lucidx.system.infrastructure.mapper;

import java.util.Collection;
import java.util.List;

import com.lucidx.system.domain.gateway.ProductPackageGateway.ResourceLink;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 产品包资源闭包关系表（{@code lx_sys_product_package_resource}）。
 */
public interface ProductPackageResourceMapper {

	@Select("""
		<script>
		SELECT pr.package_id, pr.resource_id, r.resource_type
		FROM lx_sys_product_package_resource pr
		LEFT JOIN lx_sys_resource r ON r.id = pr.resource_id
		WHERE pr.package_id IN
		<foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
		ORDER BY pr.package_id, pr.resource_id
		</script>
		""")
	List<ResourceLink> links(@Param("ids") List<Long> ids);

	@Select("select resource_id from lx_sys_product_package_resource "
		+ "where package_id = #{packageId} order by resource_id")
	List<Long> selectResourceIds(@Param("packageId") long packageId);

	@Delete("delete from lx_sys_product_package_resource where package_id = #{packageId}")
	int deleteByPackageId(@Param("packageId") long packageId);

	@Delete("delete from lx_sys_product_package_resource where resource_id = #{resourceId}")
	int deleteByResourceId(@Param("resourceId") long resourceId);

	@Select("select count(*) from lx_sys_product_package_resource where resource_id = #{resourceId}")
	long countByResourceId(@Param("resourceId") long resourceId);

	@Insert("<script>"
		+ "insert into lx_sys_product_package_resource (package_id, resource_id) values "
		+ "<foreach collection='resourceIds' item='resourceId' separator=','>"
		+ "(#{packageId}, #{resourceId})"
		+ "</foreach>"
		+ " on conflict do nothing"
		+ "</script>")
	int insertBatch(@Param("packageId") long packageId, @Param("resourceIds") Collection<Long> resourceIds);
}
