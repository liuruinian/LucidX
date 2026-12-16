package com.lucidx.system.app.service.support;

import com.lucidx.system.domain.model.entity.RoleResourceCleanup;

import java.util.Set;

/**
 * 租户权限池变更预览/执行结果。
 *
 * @param added               相对当前有效池新增的资源
 * @param removed             相对当前有效池回收的资源
 * @param effectivePool       变更后的有效权限池（PACKAGE ∪ MANUAL）
 * @param cleanup             待清理/已清理的超权角色授权
 * @param sessionInvalidated  是否需要/已递增租户会话版本
 */
public record TenantPoolChange(Set<Long> added,
                               Set<Long> removed,
                               Set<Long> effectivePool,
                               RoleResourceCleanup cleanup,
                               boolean sessionInvalidated) {
}
