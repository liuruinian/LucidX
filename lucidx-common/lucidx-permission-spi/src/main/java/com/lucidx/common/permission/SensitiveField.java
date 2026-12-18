package com.lucidx.common.permission;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * DTO 受保护字段。缺少服务端 FieldPolicyCarrier 元数据时序列化省略该字段。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
public @interface SensitiveField {
    String value();

    Mask mask() default Mask.REDACT;

    enum Mask {EMAIL, MOBILE, REDACT}
}
