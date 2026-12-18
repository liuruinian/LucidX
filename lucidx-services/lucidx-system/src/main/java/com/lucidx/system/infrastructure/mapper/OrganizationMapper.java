package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.common.tenant.TenantIgnore;
import com.lucidx.system.domain.model.entity.OrganizationReference;
import com.lucidx.system.infrastructure.dataobject.OrganizationDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OrganizationMapper extends BaseMapper<OrganizationDO> {
    @Select("select id, organization_code, organization_name, sort_no, status "
        + "from lx_sys_organization where id = #{id} for update")
    OrganizationDO lockById(@Param("id") long id);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("select '组织' as kind, id, organization_name as name from lx_sys_organization "
        + "where tenant_id = #{tenantId} order by id limit 20")
    List<OrganizationReference> listByTenant(@Param("tenantId") long tenantId);
}
