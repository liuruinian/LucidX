package com.lucidx.common.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 编译期操作描述，只提取主键，不序列化参数、返回对象或敏感字段。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Audited {
	String operation();

	String targetType();

	int targetIndex() default 0;

	String targetProperty() default "id";

	boolean fromResult() default false;

	boolean tenantFromTarget() default false;

	boolean countResult() default false;

	AuditSensitivity sensitivity() default AuditSensitivity.NORMAL;

	int sampleRate() default 100;

	int retentionDays() default 0;

	AuditFailurePolicy failurePolicy() default AuditFailurePolicy.FAIL_CLOSED;

	AuditArchivePolicy archivePolicy() default AuditArchivePolicy.HASH_CHAIN;
}
