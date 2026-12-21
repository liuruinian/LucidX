package com.lucidx.system.infrastructure.security;

import jakarta.validation.constraints.AssertTrue;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 内部接口鉴权配置，前缀 {@code lucidx.system.internal}。
 *
 * <p>{@code token} 没有默认值：留空即拒绝一切内部调用。给一个"开发默认令牌"会让
 * 生产漏配配置时内部接口直接对外敞开，这是不可接受的默认值。</p>
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.system.internal")
public class InternalApiProperties {

	/**
	 * 兼容原配置名。关闭或改写路径会让公开策略与内部过滤器不一致，必须拒绝启动。
	 */
	private boolean enabled = true;

	/**
	 * 共享令牌，由部署环境注入（INTERNAL_API_TOKEN）
	 */
	private @Nullable String token;

	/**
	 * 需要鉴权的路径前缀
	 */
	private String pathPrefix = "/internal/";

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public @Nullable String getToken() {
		return this.token;
	}

	public void setToken(@Nullable String token) {
		this.token = token;
	}

	public String getPathPrefix() {
		return this.pathPrefix;
	}

	public void setPathPrefix(String pathPrefix) {
		this.pathPrefix = pathPrefix;
	}

	@AssertTrue(message = "内部接口鉴权必须启用且保护 /internal/ 固定路径")
	public boolean isProtectionValid() {
		return this.enabled && "/internal/".equals(this.pathPrefix);
	}
}
