package com.lucidx.system.app.dto;

import java.util.List;

import lombok.Data;

/**
 * API 授权保存入参。
 */
@Data
public class ApiKeyAuthorizeCmd {

	private List<Long> routeIds;
}
