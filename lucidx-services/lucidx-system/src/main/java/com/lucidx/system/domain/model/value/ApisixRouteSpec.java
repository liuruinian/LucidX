package com.lucidx.system.domain.model.value;

import java.util.List;

/**
 * 同步到 APISIX 的路由声明。
 */
public record ApisixRouteSpec(
        String routeId,
        String routeKey,
        String routeName,
        String method,
        String uri,
        List<String> hosts,
        List<UpstreamNode> upstreamNodes,
        String hostHeader,
        boolean aclEnabled
) {
}
