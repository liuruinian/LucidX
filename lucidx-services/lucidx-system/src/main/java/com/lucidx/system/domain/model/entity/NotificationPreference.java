package com.lucidx.system.domain.model.entity;

/** 用户通知偏好。 */
public record NotificationPreference(String channel, String notificationType, boolean enabled) {
}
