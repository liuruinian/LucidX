package com.lucidx.system.app.vo;

import org.jspecify.annotations.Nullable;

/** 审计哈希链区间验证结果。 */
public record AuditArchiveVerificationVO(String chainId, long fromSequence, long toSequence,
		long checked, boolean valid, @Nullable String reasonCode) {
}
