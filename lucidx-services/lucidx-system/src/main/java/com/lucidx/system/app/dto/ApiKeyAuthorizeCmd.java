package com.lucidx.system.app.dto;

import lombok.Data;

import java.util.List;

/**
 * API 授权保存入参。
 */
@Data
public class ApiKeyAuthorizeCmd {

    private List<Long> routeIds;
}
