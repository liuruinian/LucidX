package com.lucidx.common.logging.property;

import java.util.Set;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** 配置独立的指标监听地址和端口。端口为 0 时由系统分配，仅供隔离测试使用。 */
@Validated
@ConfigurationProperties("lucidx.metrics")
public record MetricsProperties(
	@DefaultValue("127.0.0.1") @NotBlank String address,
	@DefaultValue("9400") @Min(0) @Max(65535) int port,
	String token
) {
	public MetricsProperties {
		if (address == null || !Set.of("127.0.0.1", "0.0.0.0", "::1").contains(address)
				|| port < 0 || port > 65535) {
			throw new IllegalArgumentException("指标监听地址或端口不合法");
		}
		if (token == null || !token.matches("[A-Za-z0-9._~+/=-]{32,512}")) {
			throw new IllegalArgumentException("启用指标监听必须提供独立的随机凭据，长度 32 至 512");
		}
	}

	@Override
	public String toString() {
		return "MetricsProperties[port=" + this.port + "]";
	}
}
