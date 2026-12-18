package com.lucidx.system.domain.ability;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.entity.Department;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * 在组织行锁内使用同一快照校验整棵树，防止循环和过深结构。
 */
public final class DepartmentHierarchy {
    public static final int MAX_DEPTH = 64;

    private DepartmentHierarchy() {
    }

    public static void validate(List<Department> departments) {
        Map<Long, Department> nodes = index(departments);
        for (Department node : departments) {
            var seen = new HashSet<Long>();
            Department current = node;
            while (current != null) {
                if (!seen.add(current.id())) fail("部门层级形成循环");
                if (seen.size() > MAX_DEPTH) fail("部门层级不能超过 64 层");
                if (current.parentId() == 0L) break;
                Department parent = nodes.get(current.parentId());
                if (parent == null || !parent.organizationId().equals(node.organizationId())) {
                    fail("上级部门不存在或不属于同一组织");
                }
                current = parent;
            }
        }
    }

    public static Map<Long, Department> index(List<Department> departments) {
        Map<Long, Department> nodes = new HashMap<>();
        for (Department node : departments) {
            if (nodes.put(node.id(), node) != null) fail("部门主键重复");
        }
        return nodes;
    }

    public static boolean activePath(Department node, Map<Long, Department> nodes) {
        var seen = new HashSet<Long>();
        Long organizationId = node == null ? null : node.organizationId();
        while (node != null) {
            if (!node.organizationId().equals(organizationId) || !node.active()
                || !seen.add(node.id()) || seen.size() > MAX_DEPTH) return false;
            if (node.parentId() == 0L) return true;
            node = nodes.get(node.parentId());
        }
        return false;
    }

    private static void fail(String message) {
        throw new ServiceException(ErrorCode.PARAM_INVALID, message);
    }
}
