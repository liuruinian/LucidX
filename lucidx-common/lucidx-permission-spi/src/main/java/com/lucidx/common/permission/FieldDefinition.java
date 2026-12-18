package com.lucidx.common.permission;

import java.util.Objects;
import java.util.Set;

/**
 * 编译期注册的字段和适用操作；权限前缀、字段名、脱敏类型不接受客户端指定。
 */
public record FieldDefinition(String name, String permissionPrefix, SensitiveField.Mask mask, Set<String> operations) {
    public FieldDefinition {
        if (name == null || !name.matches("[a-zA-Z][a-zA-Z0-9_]{0,63}")) throw new IllegalArgumentException("字段名无效");
        if (permissionPrefix == null || !permissionPrefix.matches("[a-zA-Z0-9_.:-]{1,128}"))
            throw new IllegalArgumentException("字段权限编码无效");
        Objects.requireNonNull(mask, "脱敏规则不能为空");
        operations = Set.copyOf(operations);
        if (operations.isEmpty() || operations.stream().anyMatch(op -> !op.matches("[a-zA-Z0-9_.:-]{1,128}"))) {
            throw new IllegalArgumentException("字段适用操作无效");
        }
    }

    public String rawPermission() {
        return permissionPrefix + ":raw";
    }

    public String maskedPermission() {
        return permissionPrefix + ":masked";
    }

    public String writePermission() {
        return permissionPrefix + ":write";
    }

    public FieldAccess grantedBy(Set<String> permissions) {
        FieldAccess.Read read = permissions.contains(rawPermission()) ? FieldAccess.Read.RAW
            : permissions.contains(maskedPermission()) ? FieldAccess.Read.MASKED : FieldAccess.Read.HIDDEN;
        return new FieldAccess(read, permissions.contains(writePermission()));
    }
}
