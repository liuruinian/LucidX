package com.lucidx.system.app.dto;

import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import lombok.Data;

/**
 * 请求调试入参。path 只能是相对路径，目标固定为配置的 APISIX 网关。
 */
@Data
public class ApiKeyDebugRequestCmd {

	@NotBlank(message = "HTTP 方法不能为空")
	private String method;

	@NotBlank(message = "请求路径不能为空")
	@Size(max = 512, message = "请求路径不超过 512 字符")
	private String path;

	@Size(max = 16)
	private Map<@Size(max = 64) String, @Size(max = 2048) String> headers;

	@Size(max = 65536, message = "请求体不超过 64KB")
	private String body;

	@Override
	public String toString() {
		return "ApiKeyDebugRequestCmd[redacted]";
	}
}
