package com.lucidx.common.metering;

/** 配额统计窗口；窗口边界由实现按 UTC 明确定义。 */
public enum QuotaWindow {
	MINUTE,
	HOUR,
	DAY,
	MONTH
}
