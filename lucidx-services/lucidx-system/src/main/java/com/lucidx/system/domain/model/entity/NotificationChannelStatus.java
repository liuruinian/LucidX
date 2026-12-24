package com.lucidx.system.domain.model.entity;

import java.time.OffsetDateTime;

/** 通知渠道状态计数。 */
public record NotificationChannelStatus(String channel, long ready, long sending,
		long delivered, long dead, OffsetDateTime lastDeliveredAt) {
}
