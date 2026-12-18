package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

import java.util.List;

/**
 * CUSTOM 是显式组织与部门集合的并集，部门不隐式展开子树，空集合不授予数据。
 */
public record RoleDataScope(List<Long> organizationIds, List<Long> departmentIds) {
    public RoleDataScope {
        organizationIds = normalize(organizationIds);
        departmentIds = normalize(departmentIds);
    }

    public static RoleDataScope empty() {
        return new RoleDataScope(List.of(), List.of());
    }

    private static List<Long> normalize(List<Long> values) {
        if (values == null) return List.of();
        if (values.size() > 100 || values.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "自定义范围最多 100 项且主键必须为正数");
        }
        return values.stream().distinct().sorted().toList();
    }

    public boolean emptySelection() {
        return organizationIds.isEmpty() && departmentIds.isEmpty();
    }
}
