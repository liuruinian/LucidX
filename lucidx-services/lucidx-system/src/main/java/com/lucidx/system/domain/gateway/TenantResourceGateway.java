package com.lucidx.system.domain.gateway;

import java.util.Collection;
import java.util.Set;

/**
 * 企业权限池端口（{@code lx_sys_tenant_resource}）。
 *
 * <p>权限池是「这个租户最多能用哪些资源」的上限：角色授权只能从池子里取，
 * 运行时的导航与鉴权也要与池子求交集。关系表同样没有 {@code tenant_id}，
 * 写操作前由调用方确认租户归属。</p>
 *
 * <p>授权来源分 {@code PACKAGE}（产品包闭包）与 {@code MANUAL}（手工补充）两类；
 * 有效权限池 = 两类并集。两类写入互不覆盖：套餐同步只替换 PACKAGE 行，
 * 手工池只替换 MANUAL 行，重叠资源优先保持 MANUAL 来源。</p>
 */
public interface TenantResourceGateway {

    /**
     * 有效权限池（PACKAGE ∪ MANUAL）
     */
    Set<Long> findResourceIds(long tenantId);

    /**
     * 产品包来源的权限池资源
     */
    Set<Long> findPackageResourceIds(long tenantId);

    /**
     * 手工补充的权限池资源
     */
    Set<Long> findManualResourceIds(long tenantId);

    /**
     * 覆盖式替换手工补充授权（保留 PACKAGE 行；重叠资源升级为 MANUAL）
     */
    void replaceManual(long tenantId, Collection<Long> resourceIds);

    /**
     * 覆盖式替换产品包授权（保留 MANUAL 行；重叠资源保持 MANUAL）
     */
    void replacePackage(long tenantId, Collection<Long> resourceIds);

    /**
     * 清理租户全部权限池关系（删除租户时使用）
     */
    void deleteByTenantId(long tenantId);
}
