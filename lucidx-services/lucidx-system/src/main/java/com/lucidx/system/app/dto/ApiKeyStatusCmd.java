package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import lombok.Data;

/**
 * API-Key 启停入参。
 */
@Data
public class ApiKeyStatusCmd {

	@NotNull(message = "状态不能为空")
	@Min(value = 0, message = "状态只能是 0 或 1")
	@Max(value = 1, message = "状态只能是 0 或 1")
	private Integer status;

	@PositiveOrZero(message = "版本不能为负数")
	private Long expectedVersion;
}
