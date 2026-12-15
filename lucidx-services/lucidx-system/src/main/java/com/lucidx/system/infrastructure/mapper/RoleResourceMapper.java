package com.lucidx.system.infrastructure.mapper;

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

    @Select("<script>select distinct resource_id from lx_sys_role_resource where role_id in "
            + "<foreach collection='roleIds' item='roleId' open='(' separator=',' close=')'>#{roleId}</foreach>"
            + "</script>")
    List<Long> selectResourceIdsByRoleIds(@Param("roleIds") Collection<Long> roleIds);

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
}
