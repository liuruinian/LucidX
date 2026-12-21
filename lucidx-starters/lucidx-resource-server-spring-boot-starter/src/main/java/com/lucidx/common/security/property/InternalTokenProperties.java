package com.lucidx.common.security.property;

import jakarta.validation.constraints.AssertTrue;

import com.lucidx.common.core.config.ProductionSettings;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 绑定独立业务服务的内部调用凭据。仅由需要跨服务访问的应用显式启用。
 *
 * @since 0.1.0
 */
@Validated
@ConfigurationProperties("lucidx.internal")
public record InternalTokenProperties(String token) {

	public InternalTokenProperties {
		ProductionSettings.secret("INTERNAL_API_TOKEN", token);
	}

	@AssertTrue(message = "内部凭据只允许一个完整的请求头值")
	public boolean isSingleValue() {
		return !this.token.contains(",");
	}

	@Override
	public String toString() {
		return "InternalTokenProperties[redacted]";
	}
}
