package com.lucidx.system.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * API-Key 与 APISIX 集成配置，前缀 {@code lucidx.apikey}。
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.apikey")
public class ApiKeyProperties {

	private String apisixAdminUrl = "http://localhost:9180";

	private String apisixAdminKey = "";

	private String apisixGatewayUrl = "http://localhost:9080";

	private boolean reconcileEnabled = true;

	private String masterKey = "";

	private String currentKeyId = "v1";

	private Map<String, String> previousKeys = new LinkedHashMap<>();

	private boolean versionedEnvelopeEnabled;

	@Min(1)
	private long reconcileIntervalMs = 60_000;

	@Min(0)
	private long reconcileInitialDelayMs = 30_000;

	@Min(1)
	@Max(1000)
	private int reconcileBatchSize = 100;

	public String getMasterKey() {
		return this.masterKey;
	}

	public void setMasterKey(String masterKey) {
		this.masterKey = masterKey;
	}

	public String getCurrentKeyId() {
		return this.currentKeyId;
	}

	public void setCurrentKeyId(String currentKeyId) {
		this.currentKeyId = currentKeyId;
	}

	public Map<String, String> getPreviousKeys() {
		return new LinkedHashMap<>(this.previousKeys);
	}

	public void setPreviousKeys(Map<String, String> previousKeys) {
		this.previousKeys = previousKeys == null ? new LinkedHashMap<>() : new LinkedHashMap<>(previousKeys);
	}

	public boolean isVersionedEnvelopeEnabled() {
		return this.versionedEnvelopeEnabled;
	}

	public void setVersionedEnvelopeEnabled(boolean versionedEnvelopeEnabled) {
		this.versionedEnvelopeEnabled = versionedEnvelopeEnabled;
	}

	public long getReconcileIntervalMs() {
		return this.reconcileIntervalMs;
	}

	public void setReconcileIntervalMs(long reconcileIntervalMs) {
		this.reconcileIntervalMs = reconcileIntervalMs;
	}

	public long getReconcileInitialDelayMs() {
		return this.reconcileInitialDelayMs;
	}

	public void setReconcileInitialDelayMs(long reconcileInitialDelayMs) {
		this.reconcileInitialDelayMs = reconcileInitialDelayMs;
	}

	public int getReconcileBatchSize() {
		return this.reconcileBatchSize;
	}

	public void setReconcileBatchSize(int reconcileBatchSize) {
		this.reconcileBatchSize = reconcileBatchSize;
	}

	public String getApisixAdminUrl() {
		return this.apisixAdminUrl;
	}

	public void setApisixAdminUrl(String apisixAdminUrl) {
		this.apisixAdminUrl = apisixAdminUrl;
	}

	public String getApisixAdminKey() {
		return this.apisixAdminKey;
	}

	public void setApisixAdminKey(String apisixAdminKey) {
		this.apisixAdminKey = apisixAdminKey;
	}

	public String getApisixGatewayUrl() {
		return this.apisixGatewayUrl;
	}

	public void setApisixGatewayUrl(String apisixGatewayUrl) {
		this.apisixGatewayUrl = apisixGatewayUrl;
	}

	public boolean isReconcileEnabled() {
		return this.reconcileEnabled;
	}

	public void setReconcileEnabled(boolean reconcileEnabled) {
		this.reconcileEnabled = reconcileEnabled;
	}

	@AssertTrue(message = "APISIX 端点须为固定 HTTP(S) 地址且不能包含凭据、查询串和片段")
	public boolean isEndpointConfigurationValid() {
		try {
			adminEndpoint();
			gatewayEndpoint();
			return true;
		}
		catch (IllegalArgumentException invalid) {
			return false;
		}
	}

	public URI adminEndpoint() {
		return endpoint(this.apisixAdminUrl);
	}

	public URI gatewayEndpoint() {
		return endpoint(this.apisixGatewayUrl);
	}

	private static URI endpoint(String value) {
		try {
			URI uri = new URI(value == null ? "" : value.trim());
			if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
					&& uri.getHost() != null && uri.getPort() != 0 && uri.getPort() <= 65535
					&& uri.getRawUserInfo() == null && uri.getRawQuery() == null
					&& uri.getRawFragment() == null && uri.normalize().equals(uri)
					&& !uri.getRawPath().startsWith("/../") && !uri.getRawPath().equals("/..")
					&& uri.getRawPath().matches("[a-zA-Z0-9_./-]*")) {
				return uri;
			}
		}
		catch (URISyntaxException invalid) {
			throw new IllegalArgumentException("APISIX 地址无效",
				new URISyntaxException("[redacted]", invalid.getReason(), invalid.getIndex()));
		}
		throw new IllegalArgumentException("APISIX 地址无效");
	}

	public static URI target(URI endpoint, String path) {
		String base = endpoint.toASCIIString();
		return URI.create(base.endsWith("/") ? base.substring(0, base.length() - 1) + path : base + path);
	}

}
