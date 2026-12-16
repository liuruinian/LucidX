package com.lucidx.system.infrastructure.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/**
 * 企业权限池（{@code lx_sys_tenant_resource}）。
 *
 * <p>无租户列：调用前必须确认目标租户可见/归属（见 {@code TenantResourceServiceImpl}）。</p>
 */
public interface TenantResourceMapper {

    @Select("select resource_id from lx_sys_tenant_resource where tenant_id = #{tenantId} order by resource_id")
    List<Long> selectResourceIds(@Param("tenantId") long tenantId);

    @Select("select resource_id from lx_sys_tenant_resource "
            + "where tenant_id = #{tenantId} and grant_source = #{source} order by resource_id")
    List<Long> selectResourceIdsBySource(@Param("tenantId") long tenantId, @Param("source") String source);

    @Delete("delete from lx_sys_tenant_resource where tenant_id = #{tenantId}")
    int deleteByTenantId(@Param("tenantId") long tenantId);

    @Delete("delete from lx_sys_tenant_resource where tenant_id = #{tenantId} and grant_source = #{source}")
    int deleteByTenantIdAndSource(@Param("tenantId") long tenantId, @Param("source") String source);

    @Delete("delete from lx_sys_tenant_resource where resource_id = #{resourceId}")
    int deleteByResourceId(@Param("resourceId") long resourceId);

    @Insert("<script>"
            + "insert into lx_sys_tenant_resource (tenant_id, resource_id, grant_source) values "
            + "<foreach collection='resourceIds' item='resourceId' separator=','>"
            + "(#{tenantId}, #{resourceId}, 'MANUAL')"
            + "</foreach>"
            + " on conflict (tenant_id, resource_id) do update set grant_source = 'MANUAL'"
            + "</script>")
    int insertManualBatch(@Param("tenantId") long tenantId, @Param("resourceIds") Collection<Long> resourceIds);

    @Insert("<script>"
            + "insert into lx_sys_tenant_resource (tenant_id, resource_id, grant_source) values "
            + "<foreach collection='resourceIds' item='resourceId' separator=','>"
            + "(#{tenantId}, #{resourceId}, 'PACKAGE')"
            + "</foreach>"
            + " on conflict do nothing"
            + "</script>")
    int insertPackageBatch(@Param("tenantId") long tenantId, @Param("resourceIds") Collection<Long> resourceIds);
}
