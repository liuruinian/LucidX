package com.lucidx.system.infrastructure.mapper;

import com.lucidx.common.tenant.TenantIgnore;
import com.lucidx.system.infrastructure.dataobject.OidcBindingRow;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * OIDC 绑定表手写 Mapper。
 *
 * <p>表带 tenant_id，但登录解析来自无租户上下文的内部调用；所有语句都显式携带 tenant_id 并标
 * {@code @TenantIgnore(CROSS_TENANT_QUERY)}，不依赖拦截器推断，避免平台视图或内部调用造成跨租户命中。</p>
 */
public interface OidcBindingMapper {

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("""
        select user_id from lx_sys_oidc_binding
        where tenant_id = #{tenantId} and issuer = #{issuer} and subject = #{subject}
        limit 1
        """)
    Long selectUserId(@Param("tenantId") long tenantId, @Param("issuer") String issuer,
                      @Param("subject") String subject);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("""
        select issuer, subject, created_at from lx_sys_oidc_binding
        where tenant_id = #{tenantId} and user_id = #{userId}
        order by created_at, issuer, subject
        """)
    List<OidcBindingRow> selectByUser(@Param("tenantId") long tenantId, @Param("userId") long userId);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Insert("""
        insert into lx_sys_oidc_binding (tenant_id, issuer, subject, user_id)
        values (#{tenantId}, #{issuer}, #{subject}, #{userId})
        """)
    int insert(@Param("tenantId") long tenantId, @Param("userId") long userId,
               @Param("issuer") String issuer, @Param("subject") String subject);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Delete("""
        delete from lx_sys_oidc_binding
        where tenant_id = #{tenantId} and user_id = #{userId} and issuer = #{issuer} and subject = #{subject}
        """)
    int delete(@Param("tenantId") long tenantId, @Param("userId") long userId,
               @Param("issuer") String issuer, @Param("subject") String subject);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Delete("delete from lx_sys_oidc_binding where tenant_id = #{tenantId} and user_id = #{userId}")
    int deleteByUser(@Param("tenantId") long tenantId, @Param("userId") long userId);
}
