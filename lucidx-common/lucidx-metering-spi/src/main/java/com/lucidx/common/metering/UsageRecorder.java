package com.lucidx.common.metering;

/** 用量采集端口；实现必须保证幂等、有界批处理和可观测性。 */
public interface UsageRecorder {

	void record(UsageEvent event);
}
