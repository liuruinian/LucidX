package com.lucidx.system.domain.model.entity;

import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.common.permission.SensitiveField;

import java.util.List;
import java.util.Set;

/**
 * 用户字段权限注册，不接受请求方定义字段或操作。密码走原有独立安全契约。
 */
public final class UserFields {
    public static final String READ = "system:user:list";
    public static final String CREATE = "system:user:create";
    public static final String UPDATE = "system:user:update";
    public static final String EXPORT = "system:user:export";
    public static final Set<String> OPERATIONS = Set.of(READ, CREATE, UPDATE, EXPORT);
    public static final FieldDefinition EMAIL = new FieldDefinition("email", "system:user:field:email", SensitiveField.Mask.EMAIL, OPERATIONS);
    public static final FieldDefinition MOBILE = new FieldDefinition("mobile", "system:user:field:mobile", SensitiveField.Mask.MOBILE, OPERATIONS);
    public static final List<FieldDefinition> DEFINITIONS = List.of(EMAIL, MOBILE);

    private UserFields() {
    }
}
