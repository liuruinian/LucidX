package com.lucidx.system.app.vo;

/** 当前用户的通知偏好。 */
public record NotificationPreferenceVO(String channel, String notificationType, boolean enabled) {
}
