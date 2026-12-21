package com.lucidx.system.infrastructure.mapper;

import java.util.Collection;
import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RoleDataScopeMapper {
	@Select("select id from lx_sys_role where id = #{roleId} for update")
	Long lockRole(@Param("roleId") long roleId);

	@Select("""
		select organization_id from lx_sys_role_scope_organization where role_id = #{roleId} order by\
		\sorganization_id\
		""")
	List<Long> organizations(@Param("roleId") long roleId);

	@Select("select department_id from lx_sys_role_scope_department where role_id = #{roleId} order by department_id")
	List<Long> departments(@Param("roleId") long roleId);

	@Select("""
		<script>
		\s\sselect role_id, organization_id as target_id
		\s\sfrom lx_sys_role_scope_organization where role_id in
		\s\s<foreach collection="ids" item="id" open="(" separator="," close=")">
		\s\s\s\s#{id}
		\s\s</foreach>
		</script>
		""")
	List<Scope> organizationsByRole(@Param("ids") Collection<Long> ids);

	@Select("""
		<script>
		\s\sselect role_id, department_id as target_id
		\s\sfrom lx_sys_role_scope_department where role_id in
		\s\s<foreach collection="ids" item="id" open="(" separator="," close=")">
		\s\s\s\s#{id}
		\s\s</foreach>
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
