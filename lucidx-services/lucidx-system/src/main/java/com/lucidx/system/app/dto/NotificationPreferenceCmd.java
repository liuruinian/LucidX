package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** 单条通知偏好。 */
public record NotificationPreferenceCmd(
	@NotBlank @Pattern(regexp = "^(IN_APP|SMTP|WEBHOOK)$") String channel,
	@NotBlank @Pattern(regexp = "^[A-Z][A-Z0-9_]{0,31}$") String notificationType,
	boolean enabled
) {
	@Override
	public String toString() {
		return "NotificationPreferenceCmd[channel=" + this.channel
			+ ", notificationType=" + this.notificationType + ", enabled=" + this.enabled + "]";
	}
}
