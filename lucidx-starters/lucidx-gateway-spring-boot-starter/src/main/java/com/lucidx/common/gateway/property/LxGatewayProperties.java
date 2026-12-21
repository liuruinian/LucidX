package com.lucidx.common.gateway.property;

import java.net.InetAddress;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import com.lucidx.common.core.constant.LxConstants;
import io.netty.util.NetUtil;
import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 网关 starter 配置，前缀 {@code lucidx.gateway}。
 *
 * <p>路由定义不在这里：走 SCG 标准的 {@code spring.cloud.gateway.routes[...]}，
 * 由 Nacos 配置下发并通过 {@code RefreshRoutesEvent} 热更新。</p>
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.gateway")
public class LxGatewayProperties {

	private final Sanitize sanitize = new Sanitize();
	@Valid
	private final Gray gray = new Gray();
	/**
	 * 总开关
	 */
	private boolean enabled = true;
	/**
	 * 保留给下游授权校验的代管请求头
	 */
	@NotBlank
	private String tenantHeader = LxConstants.HEADER_TENANT_ID;

	private List<String> trustedProxies = List.of();

	public List<String> getTrustedProxies() {
		return this.trustedProxies;
	}

	public void setTrustedProxies(List<String> addresses) {
		this.trustedProxies = addresses == null ? List.of() : addresses.stream()
			.filter(value -> !value.isBlank())
			.map(value -> {
				InetAddress address = NetUtil.createInetAddressFromIpAddressString(value.trim());
				if (address == null) {
					throw new IllegalArgumentException("trusted-proxies 只允许具体 IP 地址");
				}
				return address.getHostAddress();
			}).distinct().toList();
	}

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getTenantHeader() {
		return this.tenantHeader;
	}

	public void setTenantHeader(String tenantHeader) {
		this.tenantHeader = tenantHeader;
	}

	public Sanitize getSanitize() {
		return this.sanitize;
	}

	public Gray getGray() {
		return this.gray;
	}

	/**
	 * 请求头净化，剥离客户端伪造的 X-Lx-*。
	 */
	public static class Sanitize {

		/**
		 * 是否启用剥离
		 */
		private boolean enabled = true;

		public boolean isEnabled() {
			return this.enabled;
		}

		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}
	}

	/**
	 * 灰度标记：按租户映射或按比例打标，结果写入下游请求头。
	 */
	public static class Gray {

		/**
		 * 是否启用灰度标记
		 */
		private boolean enabled = true;

		/**
		 * 下发的灰度标记头
		 */
		@NotBlank
		private String header = "X-Lx-Gray";

		/**
		 * 显式指定某些租户的灰度标记
		 */
		private Map<String, String> tenantTags = Map.of();

		/**
		 * 未显式指定时按租户哈希分配的百分比（0=关闭，100=全量）
		 */
		@Min(0)
		@Max(100)
		private int percentage = 0;

		/**
		 * 命中时使用的标记值
		 */
		private String defaultTag = "gray";

		public boolean isEnabled() {
			return this.enabled;
		}

		public void setEnabled(boolean enabled) {
			this.enabled = enabled;
		}

		public String getHeader() {
			return this.header;
		}

		public void setHeader(String header) {
			this.header = header;
		}

		public Map<String, String> getTenantTags() {
			return this.tenantTags;
		}

		public void setTenantTags(@Nullable Map<String, String> tenantTags) {
			this.tenantTags = tenantTags == null
				? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(tenantTags));
		}

		public int getPercentage() {
			return this.percentage;
		}

		public void setPercentage(int percentage) {
			this.percentage = percentage;
		}

		public String getDefaultTag() {
			return this.defaultTag;
		}

		public void setDefaultTag(String defaultTag) {
			this.defaultTag = defaultTag;
		}
	}
}
