package com.lucidx.system.infrastructure.mapper;

import com.lucidx.common.tenant.TenantIgnore;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/**
 * 角色-资源关系表（{@code lx_sys_role_resource}）。
 *
 * <p>没有租户列：调用前必须确认角色归属（见 {@code RoleGatewayImpl}）。
 * 批量插入用 {@code foreach} 拼一条多值 INSERT，而不是逐行插——
 * 展开后单角色可能有上千行，逐行往返会把一次授权拖到几秒。</p>
 */
public interface RoleResourceMapper {

    @Select("select resource_id from lx_sys_role_resource where role_id = #{roleId} order by resource_id")
    List<Long> selectResourceIds(@Param("roleId") long roleId);

    @Select("""
        <script>
          select link.role_id, link.resource_id
          from lx_sys_role r
          join lx_sys_role_resource link on link.role_id = r.id
          where r.tenant_id = #{tenantId} and r.id in
          <foreach collection="roleIds" item="roleId" open="(" separator="," close=")">
            #{roleId}
          </foreach>
        </script>
        """)
    List<Grant> selectGrants(@Param("tenantId") long tenantId, @Param("roleIds") Collection<Long> roleIds);

    record Grant(long roleId, long resourceId) {
    }

    @Insert("<script>"
        + "insert into lx_sys_role_resource (role_id, resource_id) values "
        + "<foreach collection='resourceIds' item='resourceId' separator=','>"
        + "(#{roleId}, #{resourceId})"
        + "</foreach>"
        + " on conflict do nothing"
        + "</script>")
    int insertBatch(@Param("roleId") long roleId, @Param("resourceIds") Collection<Long> resourceIds);

    @Delete("delete from lx_sys_role_resource where role_id = #{roleId}")
    int deleteByRoleId(@Param("roleId") long roleId);

    @Delete("delete from lx_sys_role_resource where resource_id = #{resourceId}")
    int deleteByResourceId(@Param("resourceId") long resourceId);

    @Select("select count(*) from lx_sys_role_resource where resource_id = #{resourceId}")
    long countByResourceId(@Param("resourceId") long resourceId);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("<script>"
        + "select count(*) from lx_sys_role_resource rr "
        + "join lx_sys_role r on r.id = rr.role_id "
        + "where r.tenant_id = #{tenantId} "
        + "<if test='allowedResourceIds != null and allowedResourceIds.size() > 0'>"
        + "and rr.resource_id not in "
        + "<foreach collection='allowedResourceIds' item='resourceId' open='(' separator=',' close=')'>"
        + "#{resourceId}" + "</foreach>"
        + "</if>"
        + "</script>")
    long countCrossTenantOutsidePool(@Param("tenantId") long tenantId,
                                     @Param("allowedResourceIds") Collection<Long> allowedResourceIds);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("<script>"
        + "select count(distinct rr.role_id) from lx_sys_role_resource rr "
        + "join lx_sys_role r on r.id = rr.role_id "
        + "where r.tenant_id = #{tenantId} "
        + "<if test='allowedResourceIds != null and allowedResourceIds.size() > 0'>"
        + "and rr.resource_id not in "
        + "<foreach collection='allowedResourceIds' item='resourceId' open='(' separator=',' close=')'>"
        + "#{resourceId}" + "</foreach>"
        + "</if>"
        + "</script>")
    long countCrossTenantAffectedRolesOutsidePool(@Param("tenantId") long tenantId,
                                                  @Param("allowedResourceIds") Collection<Long> allowedResourceIds);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Delete("<script>"
        + "delete from lx_sys_role_resource "
        + "where role_id in (select id from lx_sys_role where tenant_id = #{tenantId}) "
        + "<if test='allowedResourceIds != null and allowedResourceIds.size() > 0'>"
        + "and resource_id not in "
        + "<foreach collection='allowedResourceIds' item='resourceId' open='(' separator=',' close=')'>"
        + "#{resourceId}" + "</foreach>"
        + "</if>"
        + "</script>")
    int deleteCrossTenantOutsidePool(@Param("tenantId") long tenantId,
                                     @Param("allowedResourceIds") Collection<Long> allowedResourceIds);
}
