package com.lucidx.system.domain.gateway;

import java.util.Collection;
import java.util.Set;

/**
 * 企业权限池端口（{@code lx_sys_tenant_resource}）。
 *
 * <p>权限池是「这个租户最多能用哪些资源」的上限：角色授权只能从池子里取，
 * 运行时的导航与鉴权也要与池子求交集。关系表同样没有 {@code tenant_id}，
 * 写操作前由调用方确认租户归属。</p>
 */
public interface TenantResourceGateway {

    Set<Long> findResourceIds(long tenantId);

    /** 覆盖式替换：池子是上限清单，不适合逐条增减 */
    void replace(long tenantId, Collection<Long> resourceIds);
}
