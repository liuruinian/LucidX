package com.lucidx.system.app.service.impl;

import com.lucidx.system.app.dto.ApiKeyDebugRequestCmd;
import com.lucidx.system.app.service.ApiKeyDebugService;
import com.lucidx.system.app.vo.GatewayDebugVO;
import com.lucidx.system.domain.gateway.ApisixGatewayPort;
import com.lucidx.system.domain.model.value.GatewayDebugResponse;
import org.springframework.stereotype.Service;

/**
 * API-Key 请求调试实现。
 */
@Service
public class ApiKeyDebugServiceImpl implements ApiKeyDebugService {

    private final ApisixGatewayPort gatewayPort;

    public ApiKeyDebugServiceImpl(ApisixGatewayPort gatewayPort) {
        this.gatewayPort = gatewayPort;
    }

    @Override
    public GatewayDebugVO debug(ApiKeyDebugRequestCmd cmd) {
        GatewayDebugResponse response = gatewayPort.send(cmd.getMethod(), cmd.getPath(), cmd.getHeaders(),
                cmd.getBody());
        GatewayDebugVO vo = new GatewayDebugVO();
        vo.setStatus(response.status());
        vo.setElapsedMs(response.elapsedMs());
        vo.setHeaders(response.headers());
        vo.setBody(response.body());
        return vo;
    }
}
