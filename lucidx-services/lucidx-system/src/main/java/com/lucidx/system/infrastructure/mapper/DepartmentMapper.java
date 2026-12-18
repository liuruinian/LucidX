package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.domain.model.entity.OrganizationReference;
import com.lucidx.system.infrastructure.dataobject.DepartmentDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DepartmentMapper extends BaseMapper<DepartmentDO> {
    @Select("select '角色数据范围' as kind, r.id, r.role_name as name from lx_sys_role_scope_organization s "
        + "join lx_sys_role r on r.id=s.role_id where s.organization_id=#{id} order by r.id limit 20")
    List<OrganizationReference> scopeOrganizationReferences(@Param("id") long organizationId);

    @Select("select '角色数据范围' as kind, r.id, r.role_name as name from lx_sys_role_scope_department s "
        + "join lx_sys_role r on r.id=s.role_id where s.department_id=#{id} order by r.id limit 20")
    List<OrganizationReference> scopeDepartmentReferences(@Param("id") long departmentId);

    @Select("select '部门' as kind, id, department_name as name from lx_sys_department "
        + "where organization_id = #{id} order by sort_no, id limit 20")
    List<OrganizationReference> organizationReferences(@Param("id") long organizationId);

    @Select("select '子部门' as kind, id, department_name as name from lx_sys_department "
        + "where parent_id = #{id} order by sort_no, id limit 20")
    List<OrganizationReference> childReferences(@Param("id") long departmentId);

    @Select("select '用户' as kind, u.id, u.username as name from lx_sys_user_department m "
        + "join lx_sys_user u on u.id = m.user_id where m.department_id = #{id} order by u.id limit 20")
    List<OrganizationReference> userReferences(@Param("id") long departmentId);
}
