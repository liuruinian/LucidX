package com.lucidx.system.domain.model.entity;

import java.util.List;

/**
 * 用户部门及岗位快照，列表顺序或重复值不构成有效变更。
 */
public record UserMembership(Long primaryDepartmentId, List<Long> departmentIds, List<Long> postIds) {
    public UserMembership {
        departmentIds = normalize(departmentIds);
        postIds = normalize(postIds);
        if (departmentIds.isEmpty()) {
            if (primaryDepartmentId != null || !postIds.isEmpty()) {
                OrganizationRules.fail("请先选择部门，空归属不能指定主部门或岗位");
            }
        } else if (primaryDepartmentId == null || !departmentIds.contains(primaryDepartmentId)) {
            OrganizationRules.fail("主部门必须属于已选择的部门");
        }
    }

    public static UserMembership empty() {
        return new UserMembership(null, List.of(), List.of());
    }

    private static List<Long> normalize(List<Long> values) {
        if (values == null) return List.of();
        if (values.size() > 100) OrganizationRules.fail("部门或岗位最多选择 100 项");
        if (values.stream().anyMatch(value -> value == null || value <= 0)) {
            OrganizationRules.fail("部门或岗位主键必须为正数");
        }
        return values.stream().distinct().sorted().toList();
    }
}
