package com.lucidx.common.notify.autoconfigure;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** 限制单条通知的尝试次数。仅在启用对应渠道时绑定其凭据。 */
@Validated
@ConfigurationProperties("lucidx.notify")
public record NotifyProperties(@DefaultValue("5") @Min(1) @Max(10) int maxAttempts) {

	@Validated
	@ConfigurationProperties("lucidx.notify.smtp")
	public record Smtp(
		@DefaultValue("") String host,
		@DefaultValue("587") @Min(1) @Max(65535) int port,
		@DefaultValue("") String sender,
		@DefaultValue("") String username,
		@DefaultValue("") String password
	) {
		@AssertTrue(message = "需要配置 SMTP 地址、发件人和账户")
		public boolean isConfigured() {
			return !this.host.isBlank() && !this.sender.isBlank()
				&& !this.username.isBlank() && !this.password.isBlank();
		}

		@Override
		public String toString() {
			return "Smtp[redacted]";
		}
	}

	@Validated
	@ConfigurationProperties("lucidx.notify.webhook")
	public record Webhook(@DefaultValue("") String endpoint, @DefaultValue("") String token) {

		@AssertTrue(message = "需要配置 Webhook 地址和独立凭据")
		public boolean isConfigured() {
			return !this.endpoint.isBlank() && !this.token.isBlank();
		}

		@Override
		public String toString() {
			return "Webhook[redacted]";
		}
	}
}
