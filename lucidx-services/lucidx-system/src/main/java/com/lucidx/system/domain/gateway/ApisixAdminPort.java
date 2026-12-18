package com.lucidx.system.domain.gateway;

import com.lucidx.system.domain.model.value.ApisixManagedRoute;
import com.lucidx.system.domain.model.value.ApisixRouteSpec;

import java.util.List;
import java.util.Map;

/**
 * APISIX Admin API 驱动端口。
 */
public interface ApisixAdminPort {

    /**
     * 校验 Admin API 可达性与 Admin Key
     */
    void preflight();

    void upsertConsumer(String appKey, Map<String, String> labels);

    void upsertCredential(String appKey, String secretKey);

    void deleteCredential(String appKey);

    void deleteConsumer(String appKey);

    void upsertRoute(ApisixRouteSpec spec);

    void disableRoute(String routeId);

    void deleteRoute(String routeId);

    List<ApisixManagedRoute> listManagedRoutes();
}
