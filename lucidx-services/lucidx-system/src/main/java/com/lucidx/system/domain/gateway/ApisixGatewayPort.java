package com.lucidx.system.domain.gateway;

import java.util.Map;

import com.lucidx.system.domain.model.value.GatewayDebugResponse;

/**
 * APISIX 网关数据面驱动端口（仅用于受控请求调试）。
 */
public interface ApisixGatewayPort {

	GatewayDebugResponse send(String method, String path, Map<String, String> headers, String body);
}
