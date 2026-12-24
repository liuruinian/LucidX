package com.lucidx.common.audit;

/** 审计写入失败时的业务策略。 */
public enum AuditFailurePolicy {
	FAIL_OPEN,
	FAIL_CLOSED
}
