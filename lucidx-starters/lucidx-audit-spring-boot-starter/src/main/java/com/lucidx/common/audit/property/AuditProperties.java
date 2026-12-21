package com.lucidx.common.audit.property;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import com.lucidx.common.audit.AuditEvent;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "lucidx.audit")
public class AuditProperties {
	private boolean enabled = true;
	@NotNull
	private AuditEvent.Source source = AuditEvent.Source.SYSTEM;
	private boolean durabilityConfirmed;
	private int maxPending = 50_000;
	private int batchSize = 50;

	private int maxAttempts = 10;

	private int retentionDays = 90;
	@NotBlank
	private String baseUrl = "http://127.0.0.1:8082";
	private String internalToken = "";

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean value) {
		this.enabled = value;
	}

	public AuditEvent.Source getSource() {
		return this.source;
	}

	public void setSource(AuditEvent.Source value) {
		this.source = value;
	}

	public boolean isDurabilityConfirmed() {
		return this.durabilityConfirmed;
	}

	public void setDurabilityConfirmed(boolean value) {
		this.durabilityConfirmed = value;
	}

	public int getMaxPending() {
		return this.maxPending;
	}

	public void setMaxPending(int value) {
		if (value < 1 || value > 1_000_000) {
			throw new IllegalArgumentException("审计队列上限无效");
		}
		this.maxPending = value;
	}

	public int getBatchSize() {
		return this.batchSize;
	}

	public void setBatchSize(int value) {
		if (value < 1 || value > 50) {
			throw new IllegalArgumentException("审计投递批次必须为 1 至 50");
		}
		this.batchSize = value;
	}

	public int getMaxAttempts() {
		return this.maxAttempts;
	}

	public void setMaxAttempts(int value) {
		if (value < 1 || value > 1000) {
			throw new IllegalArgumentException("审计最大投递次数必须为 1 至 1000");
		}
		this.maxAttempts = value;
	}

	public int getRetentionDays() {
		return this.retentionDays;
	}

	public void setRetentionDays(int value) {
		if (value < 1 || value > 3650) {
			throw new IllegalArgumentException("审计保留期限无效");
		}
		this.retentionDays = value;
	}

	public String getBaseUrl() {
		return this.baseUrl;
	}

	public void setBaseUrl(String value) {
		this.baseUrl = value;
	}

	public String getInternalToken() {
		return this.internalToken;
	}

	public void setInternalToken(String value) {
		this.internalToken = value;
	}
}
