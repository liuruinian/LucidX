package com.lucidx.system.app.dto;

import java.util.List;

import jakarta.validation.constraints.PositiveOrZero;

import lombok.Data;

/**
 * API 授权保存入参。
 */
@Data
public class ApiKeyAuthorizeCmd {

	private List<Long> routeIds;

	@PositiveOrZero(message = "版本不能为负数")
	private Long expectedVersion;
}
