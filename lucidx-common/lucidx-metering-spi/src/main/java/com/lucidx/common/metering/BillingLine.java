package com.lucidx.common.metering;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/** 账单只读行；金额使用 BigDecimal 和明确币种。 */
public record BillingLine(String metricCode, BigDecimal quantity, BigDecimal amount, String currency) {

	private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

	public BillingLine {
		metricCode = UsageEvent.requireCode(metricCode, "metricCode");
		if (quantity == null || quantity.signum() <= 0) {
			throw new IllegalArgumentException("quantity 必须大于 0");
		}
		if (amount == null || amount.signum() < 0) {
			throw new IllegalArgumentException("amount 不能为负数");
		}
		currency = UsageEvent.requireNonNull(currency, "currency");
		if (!CURRENCY.matcher(currency).matches()) {
			throw new IllegalArgumentException("currency 必须是三位大写 ISO 4217 代码");
		}
	}
}
