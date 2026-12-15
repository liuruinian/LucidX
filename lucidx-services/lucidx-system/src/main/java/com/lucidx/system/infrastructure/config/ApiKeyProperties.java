package com.lucidx.system.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * API-Key 与 APISIX 集成配置，前缀 {@code lucidx.apikey}。
 */
@ConfigurationProperties(prefix = "lucidx.apikey")
public class ApiKeyProperties {

    private String apisixAdminUrl = "http://localhost:9180";

    private String apisixAdminKey = "";

    private String apisixGatewayUrl = "http://localhost:9080";

    private boolean reconcileEnabled = true;

    public String getApisixAdminUrl() {
        return apisixAdminUrl;
    }

    public void setApisixAdminUrl(String apisixAdminUrl) {
        this.apisixAdminUrl = apisixAdminUrl;
    }

    public String getApisixAdminKey() {
        return apisixAdminKey;
    }

    public void setApisixAdminKey(String apisixAdminKey) {
        this.apisixAdminKey = apisixAdminKey;
    }

    public String getApisixGatewayUrl() {
        return apisixGatewayUrl;
    }

    public void setApisixGatewayUrl(String apisixGatewayUrl) {
        this.apisixGatewayUrl = apisixGatewayUrl;
    }

    public boolean isReconcileEnabled() {
        return reconcileEnabled;
    }

    public void setReconcileEnabled(boolean reconcileEnabled) {
        this.reconcileEnabled = reconcileEnabled;
    }
}
