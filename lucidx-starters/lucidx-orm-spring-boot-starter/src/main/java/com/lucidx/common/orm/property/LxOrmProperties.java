package com.lucidx.common.orm.property;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * orm starter 配置，前缀 {@code lucidx.orm}。
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.orm")
public class LxOrmProperties {

	/**
	 * 总开关（同时由 {@code @ConditionalOnProperty} 守门，这里保留是为了元数据完整）
	 */
	private boolean enabled = true;

	/**
	 * 是否注册分页拦截器
	 */
	private boolean paginationEnabled = true;

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public boolean isPaginationEnabled() {
		return this.paginationEnabled;
	}

	public void setPaginationEnabled(boolean paginationEnabled) {
		this.paginationEnabled = paginationEnabled;
	}
}
