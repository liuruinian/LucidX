package com.lucidx.common.metering;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/** 租户月度账单只读模型；不表示发票、支付或订阅状态。 */
public record BillingSummary(long tenantId, YearMonth period, List<BillingLine> lines, BigDecimal total,
		String currency) {

	public BillingSummary {
		if (tenantId <= 0) {
			throw new IllegalArgumentException("tenantId 必须大于 0");
		}
		period = UsageEvent.requireNonNull(period, "period");
		lines = List.copyOf(lines);
		if (total == null || total.signum() < 0) {
			throw new IllegalArgumentException("total 不能为负数");
		}
		currency = UsageEvent.requireNonNull(currency, "currency");
		BigDecimal sum = BigDecimal.ZERO;
		for (BillingLine line : lines) {
			if (!currency.equals(line.currency())) {
				throw new IllegalArgumentException("账单行币种必须一致");
			}
			sum = sum.add(line.amount());
		}
		if (sum.compareTo(total) != 0) {
			throw new IllegalArgumentException("total 必须等于账单行金额合计");
		}
	}
}
