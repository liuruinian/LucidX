package com.lucidx.common.metering;

import java.math.BigDecimal;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/** 配额评估结果；拒绝时只返回稳定原因码，不返回内部明细。 */
public record QuotaDecision(long tenantId, String metricCode, BigDecimal used, BigDecimal limit,
		QuotaWindow window, boolean allowed, @Nullable String reasonCode) {

	private static final Pattern REASON_CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");

	public QuotaDecision {
		if (tenantId <= 0) {
			throw new IllegalArgumentException("tenantId 必须大于 0");
		}
		metricCode = UsageEvent.requireCode(metricCode, "metricCode");
		if (used == null || used.signum() < 0) {
			throw new IllegalArgumentException("used 不能为负数");
		}
		if (limit == null || limit.signum() <= 0) {
			throw new IllegalArgumentException("limit 必须大于 0");
		}
		window = UsageEvent.requireNonNull(window, "window");
		if (allowed) {
			if (reasonCode != null) {
				throw new IllegalArgumentException("允许结果不能携带 reasonCode");
			}
		}
		else {
			if (reasonCode == null || !REASON_CODE.matcher(reasonCode).matches()) {
				throw new IllegalArgumentException("拒绝结果必须携带合法 reasonCode");
			}
		}
	}
}
