package com.lucidx.system.domain.gateway;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.OpenApiRoute;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 全局 OpenAPI 路由持久化端口。
 */
public interface OpenApiRouteGateway {

    Optional<OpenApiRoute> findById(long id);

    PageResult<OpenApiRoute> page(String keyword, String status, int pageNum, int pageSize);

    List<OpenApiRoute> listAll();

    List<OpenApiRoute> listActive();

    boolean existsByRouteKey(String routeKey, Long excludeId);

    void insert(OpenApiRoute route);

    void update(OpenApiRoute route);

    void deleteById(long id);

    void updateSyncStatus(long id, String syncStatus, String message, OffsetDateTime at);
}
