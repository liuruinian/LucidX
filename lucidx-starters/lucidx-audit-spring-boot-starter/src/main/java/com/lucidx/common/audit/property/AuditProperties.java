package com.lucidx.common.audit.property;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import com.lucidx.common.audit.AuditArchivePolicy;
import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditFailurePolicy;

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

	private Map<String, Integer> sampleRates = new LinkedHashMap<>();

	private Map<String, Integer> operationRetentionDays = new LinkedHashMap<>();

	private Map<String, AuditFailurePolicy> failurePolicies = new LinkedHashMap<>();

	private Map<String, AuditArchivePolicy> archivePolicies = new LinkedHashMap<>();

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

	public Map<String, Integer> getSampleRates() {
		return Map.copyOf(this.sampleRates);
	}

	public void setSampleRates(Map<String, Integer> values) {
		this.sampleRates = integerMap(values, 0, 100, "审计采样率");
	}

	public Map<String, Integer> getOperationRetentionDays() {
		return Map.copyOf(this.operationRetentionDays);
	}

	public void setOperationRetentionDays(Map<String, Integer> values) {
		this.operationRetentionDays = integerMap(values, 1, 3650, "审计操作保留期");
	}

	public Map<String, AuditFailurePolicy> getFailurePolicies() {
		return Map.copyOf(this.failurePolicies);
	}

	public void setFailurePolicies(Map<String, AuditFailurePolicy> values) {
		this.failurePolicies = enumMap(values, "审计失败策略");
	}

	public Map<String, AuditArchivePolicy> getArchivePolicies() {
		return Map.copyOf(this.archivePolicies);
	}

	public void setArchivePolicies(Map<String, AuditArchivePolicy> values) {
		this.archivePolicies = enumMap(values, "审计归档策略");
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

	private static Map<String, Integer> integerMap(Map<String, Integer> values, int minimum, int maximum,
			String label) {
		Map<String, Integer> validated = new LinkedHashMap<>();
		if (values != null) {
			for (Map.Entry<String, Integer> entry : values.entrySet()) {
				requireOperation(entry.getKey());
				Integer value = entry.getValue();
				if (value == null || value < minimum || value > maximum) {
					throw new IllegalArgumentException(label + "无效");
				}
				validated.put(entry.getKey(), value);
			}
		}
		return Map.copyOf(validated);
	}

	private static <T> Map<String, T> enumMap(Map<String, T> values, String label) {
		Map<String, T> validated = new LinkedHashMap<>();
		if (values != null) {
			for (Map.Entry<String, T> entry : values.entrySet()) {
				requireOperation(entry.getKey());
				if (entry.getValue() == null) {
					throw new IllegalArgumentException(label + "无效");
				}
				validated.put(entry.getKey(), entry.getValue());
			}
		}
		return Map.copyOf(validated);
	}

	private static void requireOperation(String operation) {
		if (operation == null || !operation.matches("[a-zA-Z0-9._:-]{1,128}")) {
			throw new IllegalArgumentException("审计操作标识无效");
		}
	}
}
