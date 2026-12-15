package com.lucidx.system.domain.gateway;

import com.lucidx.system.domain.model.value.GatewayDebugResponse;

import java.util.Map;

/**
 * APISIX 网关数据面驱动端口（仅用于受控请求调试）。
 */
public interface ApisixGatewayPort {

    GatewayDebugResponse send(String method, String path, Map<String, String> headers, String body);
}
