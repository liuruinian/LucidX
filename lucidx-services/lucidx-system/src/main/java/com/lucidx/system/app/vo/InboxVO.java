package com.lucidx.system.app.vo;
import java.time.OffsetDateTime;

import com.lucidx.system.domain.model.entity.InboxMessage;

public record InboxVO(
    long id,
    String subject,
    String body,
    OffsetDateTime createdAt,
    OffsetDateTime readAt
) {
    public static InboxVO from(InboxMessage message) {
        return new InboxVO(message.id(), message.subject(), message.body(), message.createdAt(), message.readAt());
    }

    @Override
    public String toString() {
        return "InboxVO[id=" + id + "]";
    }
}
