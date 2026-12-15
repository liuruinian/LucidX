package com.lucidx.system.domain.model.value;

import java.util.List;
import java.util.Map;

/**
 * APISIX 网关调试响应。
 */
public record GatewayDebugResponse(
        int status,
        long elapsedMs,
        Map<String, List<String>> headers,
        String body
) {
}
