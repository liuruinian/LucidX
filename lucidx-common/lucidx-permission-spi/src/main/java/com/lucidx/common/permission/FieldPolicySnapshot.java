package com.lucidx.common.permission;

import java.util.Map;

/**
 * 操作级字段快照。无主体只允许全隐藏、不可写的拒绝结果，不伪造原文访问。
 */
public record FieldPolicySnapshot(Long tenantId, Long userId, Long sessionVersion, String operation,
                                  Map<String, FieldAccess> fields) {
    public FieldPolicySnapshot {
        if (operation == null || !operation.matches("[a-zA-Z0-9_.:-]{1,128}")) throw new IllegalArgumentException("字段操作无效");
        fields = Map.copyOf(fields);
        if (fields.size() > 100 || fields.keySet().stream().anyMatch(key -> !key.matches("[a-zA-Z0-9_.:-]{1,128}"))) {
            throw new IllegalArgumentException("字段策略集合无效");
        }
        if (fields.values().stream().anyMatch(FieldAccess::privileged)
            && (tenantId == null || tenantId <= 0 || userId == null || userId <= 0 || sessionVersion == null || sessionVersion < 0)) {
            throw new IllegalArgumentException("字段授权缺少可信主体或版本");
        }
    }

    public static FieldPolicySnapshot deny(String operation) {
        return new FieldPolicySnapshot(null, null, null, operation, Map.of());
    }

    public FieldAccess access(String key) {
        return fields.getOrDefault(key, FieldAccess.hidden());
    }
}
