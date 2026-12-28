package com.lucidx.common.metering;

import java.math.BigDecimal;

/** 租户指标配额定义。 */
public record QuotaDefinition(long tenantId, String metricCode, BigDecimal limit, QuotaWindow window) {

	public QuotaDefinition {
		if (tenantId <= 0) {
			throw new IllegalArgumentException("tenantId 必须大于 0");
		}
		metricCode = UsageEvent.requireCode(metricCode, "metricCode");
		if (limit == null || limit.signum() <= 0) {
			throw new IllegalArgumentException("limit 必须大于 0");
		}
		window = UsageEvent.requireNonNull(window, "window");
	}
}
