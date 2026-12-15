package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.tenant.TenantIgnore;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindDO;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindRefRow;
import com.lucidx.system.infrastructure.dataobject.ApiKeyBindRow;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * API-Key 绑定 Mapper。
 *
 * <p>常规 CRUD 走 BaseMapper，租户拦截器自动补 tenant_id；
 * 仅 AppKey 全局唯一检查与定时对账是显式跨租户查询。</p>
 */
public interface ApiKeyBindMapper extends BaseMapper<ApiKeyBindDO> {

    String ROW_COLUMNS = """
            b.id, b.tenant_id, t.tenant_code, b.customer_code, b.customer_name, b.customer_type,
            b.contact_person, b.contact_phone, b.contact_email, b.region, b.app_key, b.secret_key,
            b.user_id, b.bind_status, b.bind_time, b.unbind_time, b.bind_by, b.status,
            b.sync_status, b.sync_message, b.last_sync_at, b.remark, b.ext_json::text as ext_json,
            b.created_by, b.created_at, b.updated_by, b.updated_at, b.del_flag, b.version
            """;

    @Select("""
            <script>
            select
            """ + ROW_COLUMNS + """
            from apisix_ak_custom_binds b
            join lx_sys_tenant t on t.id = b.tenant_id
            where b.del_flag = '0'
              and t.del_flag = '0'
            <if test="keyword != null and keyword != ''">
              and (
                lower(b.customer_code) like lower(concat('%', #{keyword}, '%'))
                or lower(b.customer_name) like lower(concat('%', #{keyword}, '%'))
                or lower(b.app_key) like lower(concat('%', #{keyword}, '%'))
                or lower(b.contact_person) like lower(concat('%', #{keyword}, '%'))
              )
            </if>
            <if test="status != null">
              and b.status = #{status}
            </if>
            <if test="bindStatus != null">
              and b.bind_status = #{bindStatus}
            </if>
            order by b.updated_at desc, b.id desc
            </script>
            """)
    IPage<ApiKeyBindRow> selectBindPage(Page<ApiKeyBindRow> page, @Param("keyword") String keyword,
                                        @Param("status") Integer status, @Param("bindStatus") Integer bindStatus);

    @Select("""
            select
            """ + ROW_COLUMNS + """
            from apisix_ak_custom_binds b
            join lx_sys_tenant t on t.id = b.tenant_id
            where b.id = #{id}
              and b.del_flag = '0'
              and t.del_flag = '0'
            limit 1
            """)
    ApiKeyBindRow selectBindRowById(@Param("id") long id);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("""
            select count(*)
            from apisix_ak_custom_binds
            where app_key = #{appKey}
            """)
    long countByAppKeyIncludingDeleted(@Param("appKey") String appKey);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("""
            select b.id, b.tenant_id, t.tenant_code
            from apisix_ak_custom_binds b
            join lx_sys_tenant t on t.id = b.tenant_id
            where b.user_id = #{userId}
              and b.del_flag = '0'
            order by b.id
            """)
    List<ApiKeyBindRefRow> selectRefsByUser(@Param("userId") long userId);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("""
            select b.id, b.tenant_id, t.tenant_code
            from apisix_ak_custom_binds b
            join lx_sys_tenant t on t.id = b.tenant_id
            where b.del_flag = '0'
            order by b.id
            """)
    List<ApiKeyBindRefRow> selectAllRefs();
}
