package com.lucidx.system.domain.model.entity;

import java.time.OffsetDateTime;

public record InboxMessage(
	long id,
	String subject,
	String body,
	String notificationType,
	OffsetDateTime createdAt,
	OffsetDateTime readAt
) {
	@Override
	public String toString() {
		return "InboxMessage[id=" + this.id + "]";
	}
}
