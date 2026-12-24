package com.lucidx.system.app.vo;

import java.time.OffsetDateTime;

/** 当前用户各投递渠道的状态计数。 */
public record NotificationChannelStatusVO(String channel, long ready, long sending,
		long delivered, long dead, OffsetDateTime lastDeliveredAt) {
}
