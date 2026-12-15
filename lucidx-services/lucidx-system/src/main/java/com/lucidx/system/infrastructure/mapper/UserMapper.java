package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.common.tenant.TenantIgnore;
import com.lucidx.system.infrastructure.dataobject.UserAuthRow;
import com.lucidx.system.infrastructure.dataobject.UserDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用户表 Mapper。
 *
 * <p>普通 CRUD 走 {@link BaseMapper}，租户拦截器自动补 {@code tenant_id}。
 * 只有认证链路的两条查询显式跨租户——它们来自没有租户上下文的内部调用，
 * 所以必须标 {@link TenantIgnore}，否则会被拦截器抛 {@code TENANT_REQUIRED}。</p>
 *
 * <p>这两条是手写 SQL，MyBatis-Plus 的逻辑删除不会生效，因此 {@code del_flag = '0'} 必须自己写。</p>
 */
public interface UserMapper extends BaseMapper<UserDO> {

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("""
            select * from lx_sys_user
            where id = #{userId}
              and tenant_id = #{tenantId}
              and del_flag = '0'
            limit 1
            """)
    UserDO selectByIdAndTenant(@Param("userId") long userId, @Param("tenantId") long tenantId);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("""
            select u.id as user_id, u.tenant_id, t.tenant_code, u.username, u.nickname,
                   u.password_hash, u.status
            from lx_sys_user u
            join lx_sys_tenant t on t.id = u.tenant_id
            where t.tenant_code = #{tenantCode}
              and u.username = #{username}
              and u.del_flag = '0'
              and t.del_flag = '0'
            limit 1
            """)
    UserAuthRow selectAuthByTenantCode(@Param("tenantCode") String tenantCode,
                                       @Param("username") String username);

    @TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
    @Select("""
            select u.id as user_id, u.tenant_id, t.tenant_code, u.username, u.nickname,
                   u.password_hash, u.status
            from lx_sys_user u
            join lx_sys_tenant t on t.id = u.tenant_id
            where u.id = #{userId}
              and u.del_flag = '0'
              and t.del_flag = '0'
            limit 1
            """)
    UserAuthRow selectAuthById(@Param("userId") long userId);
}
