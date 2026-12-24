package com.lucidx.system.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** OpenAPI 开发者门户配置。 */
@Validated
@ConfigurationProperties(prefix = "lucidx.developer-portal")
public class DeveloperPortalProperties {

	private boolean enabled;

	@Min(0)
	@Max(3600)
	private int maxClockSkewSeconds = 300;

	@Min(60)
	@Max(86400)
	private int replayTtlSeconds = 600;

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public int getMaxClockSkewSeconds() {
		return this.maxClockSkewSeconds;
	}

	public void setMaxClockSkewSeconds(int maxClockSkewSeconds) {
		this.maxClockSkewSeconds = maxClockSkewSeconds;
	}

	public int getReplayTtlSeconds() {
		return this.replayTtlSeconds;
	}

	public void setReplayTtlSeconds(int replayTtlSeconds) {
		this.replayTtlSeconds = replayTtlSeconds;
	}

}
