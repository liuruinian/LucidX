package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import lombok.Data;

/** 开发者门户调用验证入参；只接受已授权路由。 */
@Data
public class DeveloperPortalVerifyCmd {

	@NotBlank(message = "HTTP 方法不能为空")
	@Pattern(regexp = "^(GET|POST|PUT|DELETE|PATCH)$", message = "不支持的 HTTP 方法")
	private String method;

	@NotBlank(message = "请求路径不能为空")
	@Size(max = 256, message = "请求路径不超过 256 字符")
	private String path;
}
