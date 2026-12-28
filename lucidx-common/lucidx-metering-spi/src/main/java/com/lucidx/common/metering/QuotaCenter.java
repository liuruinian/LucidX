package com.lucidx.common.metering;

import java.math.BigDecimal;

/** 配额评估端口；实现必须处理并发累计、窗口边界和失败关闭策略。 */
public interface QuotaCenter {

	QuotaDecision evaluate(long tenantId, String metricCode, BigDecimal requested);
}
