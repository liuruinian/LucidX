package com.lucidx.system.infrastructure.mapper;

import java.util.List;
import java.util.Set;

import com.lucidx.common.tenant.TenantIgnore;
import com.lucidx.system.domain.gateway.ProductPackageGateway.Impact;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 平台产品包变更专用。每批均通过产品包和租户集合同时限定目标。
 * 权限池保留手工来源，角色回收以变更后的有效权限池为准。
 */
public interface ProductPackagePoolMapper {

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("""
		<script>
		WITH target(resource_id) AS (
			VALUES <foreach collection="target" item="id" separator=",">(CAST(#{id} AS bigint))</foreach>
		), bound AS (
			SELECT id, session_version FROM lx_sys_tenant
			WHERE package_id = #{packageId} AND id IN
			<foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
		), cleanup AS (
			SELECT r.tenant_id, count(*) AS grants, count(DISTINCT r.id) AS roles
			FROM bound b JOIN lx_sys_role r ON r.tenant_id = b.id
			JOIN lx_sys_role_resource rr ON rr.role_id = r.id
			LEFT JOIN target t ON t.resource_id = rr.resource_id
			LEFT JOIN lx_sys_tenant_resource m ON m.tenant_id = b.id
				AND m.resource_id = rr.resource_id AND m.grant_source = 'MANUAL'
			WHERE t.resource_id IS NULL AND m.resource_id IS NULL
			GROUP BY r.tenant_id
		)
		SELECT b.id AS tenant_id, b.session_version, coalesce(c.grants, 0) AS grants,
			coalesce(c.roles, 0) AS roles,
			(EXISTS (
				SELECT 1 FROM lx_sys_tenant_resource p LEFT JOIN target t ON t.resource_id = p.resource_id
				WHERE p.tenant_id = b.id AND p.grant_source = 'PACKAGE' AND t.resource_id IS NULL
			) OR EXISTS (
				SELECT 1 FROM target t LEFT JOIN lx_sys_tenant_resource p
					ON p.resource_id = t.resource_id AND p.tenant_id = b.id
				WHERE p.resource_id IS NULL
			)) AS pool_changed
		FROM bound b LEFT JOIN cleanup c ON c.tenant_id = b.id ORDER BY b.id
		</script>
		""")
	List<Impact> impacts(@Param("packageId") long packageId, @Param("ids") List<Long> ids,
			@Param("target") Set<Long> target);

	@Delete("""
		<script>
		DELETE FROM lx_sys_tenant_resource WHERE grant_source = 'PACKAGE' AND tenant_id IN (
			SELECT id FROM lx_sys_tenant WHERE package_id = #{packageId} AND id IN
			<foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
		)
		</script>
		""")
	int removePackageRows(@Param("packageId") long packageId, @Param("ids") List<Long> ids);

	@Insert("""
		<script>
		INSERT INTO lx_sys_tenant_resource(tenant_id, resource_id, grant_source)
		SELECT t.id, pr.resource_id, 'PACKAGE'
		FROM lx_sys_tenant t JOIN lx_sys_product_package_resource pr ON pr.package_id = t.package_id
		WHERE t.package_id = #{packageId} AND t.id IN
		<foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
		ON CONFLICT (tenant_id, resource_id) DO NOTHING
		</script>
		""")
	int addPackageRows(@Param("packageId") long packageId, @Param("ids") List<Long> ids);

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Delete("""
		<script>
		DELETE FROM lx_sys_role_resource rr
		WHERE EXISTS (
			SELECT 1 FROM lx_sys_role r JOIN lx_sys_tenant t ON t.id = r.tenant_id
			WHERE rr.role_id = r.id AND t.package_id = #{packageId} AND t.id IN
			<foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
			AND NOT EXISTS (
				SELECT 1 FROM lx_sys_tenant_resource p
				WHERE p.tenant_id = r.tenant_id AND p.resource_id = rr.resource_id
			)
		)
		</script>
		""")
	int revokeOutsidePool(@Param("packageId") long packageId, @Param("ids") List<Long> ids);

	@Update("""
		<script>
		UPDATE lx_sys_tenant SET session_version = session_version + 1
		WHERE package_id = #{packageId} AND id IN
		<foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
		</script>
		""")
	int bumpSessions(@Param("packageId") long packageId, @Param("ids") List<Long> ids);
}
