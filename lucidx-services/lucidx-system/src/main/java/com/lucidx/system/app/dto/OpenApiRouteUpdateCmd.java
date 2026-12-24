package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 编辑 OpenAPI 路由入参（路由标识不可修改）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class OpenApiRouteUpdateCmd extends OpenApiRouteCreateCmd {

	@NotNull(message = "主键不能为空")
	private Long id;

	@PositiveOrZero(message = "版本不能为负数")
	private Long expectedVersion;
}
