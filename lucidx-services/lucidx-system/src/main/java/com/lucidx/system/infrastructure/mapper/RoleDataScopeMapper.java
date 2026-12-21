package com.lucidx.system.infrastructure.mapper;

import org.apache.ibatis.annotations.*;

import java.util.Collection;
import java.util.List;

@Mapper
public interface RoleDataScopeMapper {
    @Select("select id from lx_sys_role where id = #{roleId} for update")
    Long lockRole(@Param("roleId") long roleId);

    @Select("select organization_id from lx_sys_role_scope_organization where role_id = #{roleId} order by organization_id")
    List<Long> organizations(@Param("roleId") long roleId);

    @Select("select department_id from lx_sys_role_scope_department where role_id = #{roleId} order by department_id")
    List<Long> departments(@Param("roleId") long roleId);

    @Select("""
        <script>
          select role_id, organization_id as target_id
          from lx_sys_role_scope_organization where role_id in
          <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
          </foreach>
        </script>
        """)
    List<Scope> organizationsByRole(@Param("ids") Collection<Long> ids);

    @Select("""
        <script>
          select role_id, department_id as target_id
          from lx_sys_role_scope_department where role_id in
          <foreach collection="ids" item="id" open="(" separator="," close=")">
            #{id}
          </foreach>
        </script>
        """)
    List<Scope> departmentsByRole(@Param("ids") Collection<Long> ids);

    record Scope(long roleId, long targetId) {
    }

    @Delete("delete from lx_sys_role_scope_organization where role_id = #{roleId}")
    void deleteOrganizations(@Param("roleId") long roleId);

    @Delete("delete from lx_sys_role_scope_department where role_id = #{roleId}")
    void deleteDepartments(@Param("roleId") long roleId);

    @Insert("insert into lx_sys_role_scope_organization (role_id, organization_id) values (#{roleId}, #{id})")
    void insertOrganization(@Param("roleId") long roleId, @Param("id") long id);

    @Insert("insert into lx_sys_role_scope_department (role_id, department_id) values (#{roleId}, #{id})")
    void insertDepartment(@Param("roleId") long roleId, @Param("id") long id);
}
