package com.lucidx.bff.config;

import java.time.Duration;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "lucidx.bff")
public class LxBffProperties {

	private boolean enabled = true;
	private boolean cookieSecure;
	@NotBlank
	@Pattern(regexp = "[!#$%&'*+.^_`|~0-9A-Za-z-]+")
	private String sessionCookieName = "lx_session";
	private Duration idleTimeout = Duration.ofMinutes(30);

	private Duration renewalInterval = Duration.ofSeconds(30);

	private Duration absoluteTimeout = Duration.ofHours(12);
	private List<String> allowedOrigins = List.of();
	private List<String> trustedProxies = List.of();
	@NotNull
	@Valid
	private Auth auth = new Auth();
	@NotNull
	@Valid
	private Gateway gateway = new Gateway();
	@NotNull
	@Valid
	private RateLimit rateLimit = new RateLimit();

	@AssertTrue(message = "会话超时至少一秒，空闲期限不得超过绝对期限，续期间隔至少一毫秒")
	public boolean isSessionTimingValid() {
		return this.idleTimeout != null && this.idleTimeout.compareTo(Duration.ofSeconds(1)) >= 0
			&& this.absoluteTimeout != null && this.absoluteTimeout.compareTo(this.idleTimeout) >= 0
			&& this.renewalInterval != null && this.renewalInterval.compareTo(Duration.ofMillis(1)) >= 0;
	}

	public void setAllowedOrigins(@Nullable List<String> origins) {
		this.allowedOrigins = origins == null ? List.of() : List.copyOf(origins);
	}

	public void setTrustedProxies(@Nullable List<String> addresses) {
		this.trustedProxies = addresses == null ? List.of() : addresses.stream()
			.filter(value -> !value.isBlank()).map(value -> {
				java.net.InetAddress address = io.netty.util.NetUtil
					.createInetAddressFromIpAddressString(value.trim());
				if (address == null) {
					throw new IllegalArgumentException("trusted-proxies 只允许具体 IP 地址");
				}
				return address.getHostAddress();
			}).distinct().toList();
	}

	@Getter
	@Setter
	public static class Auth {
		private String baseUrl = "lb://lucidx-auth";
		private String jwksUri = "http://127.0.0.1:8081/oauth2/jwks";
		private String clientId = "lucidx-bff";
		private String clientSecret = "";
		private String issuer = "http://127.0.0.1:8081";
		private String redirectUri = "http://localhost:3001/bff/callback";
		private String scope = "openid profile api";
		private String internalToken = "";
	}

	@Getter
	@Setter
	public static class Gateway {
		private String baseUrl = "lb://lucidx-gateway";

		private int maxResponseBytes = 16 * 1024 * 1024;

		public void setMaxResponseBytes(int maxResponseBytes) {
			if (maxResponseBytes < 256 * 1024 || maxResponseBytes > 128 * 1024 * 1024) {
				throw new IllegalArgumentException("BFF 代理响应上限只允许 256 KiB 到 128 MiB");
			}
			this.maxResponseBytes = maxResponseBytes;
		}
	}

	@Getter
	@Setter
	public static class RateLimit {
		private Duration ipWindow = Duration.ofMinutes(5);
		@Positive
		private int ipMaxAttempts = 30;
		private Duration accountWindow = Duration.ofMinutes(5);
		@Positive
		private int accountMaxAttempts = 5;

		@AssertTrue(message = "登录限流时间窗口至少一毫秒")
		public boolean isWindowValid() {
			return this.ipWindow != null && this.ipWindow.compareTo(Duration.ofMillis(1)) >= 0
				&& this.accountWindow != null && this.accountWindow.compareTo(Duration.ofMillis(1)) >= 0;
		}
	}
}
