package com.lucidx.common.audit.property;

import com.lucidx.common.audit.AuditEvent;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "lucidx.audit")
public class AuditProperties {
    private boolean enabled = true;
    private AuditEvent.Source source = AuditEvent.Source.SYSTEM;
    private boolean durabilityConfirmed;
    private int maxPending = 50_000;
    private int batchSize = 50;

    private int maxAttempts = 10;

    private int retentionDays = 90;
    private String baseUrl = "http://127.0.0.1:8082";
    private String internalToken = "";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean value) {
        enabled = value;
    }

    public AuditEvent.Source getSource() {
        return source;
    }

    public void setSource(AuditEvent.Source value) {
        source = value;
    }

    public boolean isDurabilityConfirmed() {
        return durabilityConfirmed;
    }

    public void setDurabilityConfirmed(boolean value) {
        durabilityConfirmed = value;
    }

    public int getMaxPending() {
        return maxPending;
    }

    public void setMaxPending(int value) {
        if (value < 1 || value > 1_000_000) throw new IllegalArgumentException("审计队列上限无效");
        maxPending = value;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int value) {
        if (value < 1 || value > 50) {
            throw new IllegalArgumentException("审计投递批次必须为 1 至 50");
        }
        batchSize = value;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int value) {
        if (value < 1 || value > 1000) {
            throw new IllegalArgumentException("审计最大投递次数必须为 1 至 1000");
        }
        maxAttempts = value;
    }

    public int getRetentionDays() {
        return retentionDays;
    }

    public void setRetentionDays(int value) {
        if (value < 1 || value > 3650) throw new IllegalArgumentException("审计保留期限无效");
        retentionDays = value;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String value) {
        baseUrl = value;
    }

    public String getInternalToken() {
        return internalToken;
    }

    public void setInternalToken(String value) {
        internalToken = value;
    }
}
