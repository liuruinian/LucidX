package com.lucidx.common.permission;

import java.util.Set;

/**
 * 服务端策略快照。集合已经完成有效角色、操作、权限池及有效组织目录的交集。
 */
public record DataScopePolicy(Long tenantId, Long userId, Long sessionVersion, String permission,
                              boolean all, boolean self, Set<Long> departmentIds, Set<Long> organizationIds,
                              Long primaryDepartmentId, Long primaryOrganizationId) {
    public DataScopePolicy {
        positive(tenantId);
        positive(userId);
        if (sessionVersion == null || sessionVersion < 0) throw new IllegalArgumentException("权限版本无效");
        if (permission == null || !permission.matches("[a-zA-Z0-9_.:-]{1,128}")) {
            throw new IllegalArgumentException("业务操作编码无效");
        }
        departmentIds = ids(departmentIds);
        organizationIds = ids(organizationIds);
        if (primaryDepartmentId != null) positive(primaryDepartmentId);
        if (primaryOrganizationId != null) positive(primaryOrganizationId);
        if ((primaryDepartmentId == null) != (primaryOrganizationId == null)) {
            throw new IllegalArgumentException("主部门与组织归属必须同时存在");
        }
    }

    public static DataScopePolicy deny(Long tenantId, Long userId, Long version, String permission) {
        return new DataScopePolicy(tenantId, userId, version, permission, false, false, Set.of(), Set.of(), null, null);
    }

    private static Set<Long> ids(Set<Long> values) {
        if (values == null || values.size() > 2000) throw new IllegalArgumentException("范围集合无效或超过 2000 项");
        values.forEach(DataScopePolicy::positive);
        return Set.copyOf(values);
    }

    private static void positive(Long id) {
        if (id == null || id <= 0) throw new IllegalArgumentException("主键必须为正数");
    }

    public boolean denied() {
        return !all && !self && departmentIds.isEmpty() && organizationIds.isEmpty();
    }

    /**
     * 创建归属始终由服务端主部门和用户决定，不允许客户端转让所有权。
     */
    public boolean permitsCreation() {
        return all || self || (primaryDepartmentId != null && departmentIds.contains(primaryDepartmentId))
            || (primaryOrganizationId != null && organizationIds.contains(primaryOrganizationId));
    }
}
