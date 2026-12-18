package com.lucidx.common.permission;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Set;

/**
 * 只接收已授予当前操作的有效角色权限；不得先把全部角色权限合并后再检查操作。
 */
public final class FieldPolicyResolver {
    private FieldPolicyResolver() {
    }

    public static FieldPolicySnapshot resolve(Long tenantId, Long userId, Long version, String operation,
                                              Collection<FieldDefinition> definitions, Collection<Set<String>> operationRoleGrants) {
        var result = new LinkedHashMap<String, FieldAccess>();
        for (var definition : definitions) {
            if (!definition.operations().contains(operation)) continue;
            FieldAccess access = FieldAccess.hidden();
            for (var grant : operationRoleGrants) access = access.union(definition.grantedBy(grant));
            if (result.putIfAbsent(definition.permissionPrefix(), access) != null) throw new IllegalArgumentException("字段定义重复");
        }
        return new FieldPolicySnapshot(tenantId, userId, version, operation, result);
    }
}
