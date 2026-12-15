package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.ApiKeyDebugRequestCmd;
import com.lucidx.system.app.vo.GatewayDebugVO;

/**
 * API-Key 请求调试用例。
 */
public interface ApiKeyDebugService {

    GatewayDebugVO debug(ApiKeyDebugRequestCmd cmd);
}
