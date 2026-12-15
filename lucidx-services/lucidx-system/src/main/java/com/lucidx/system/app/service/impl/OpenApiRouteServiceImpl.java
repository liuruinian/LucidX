package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.OpenApiRouteCreateCmd;
import com.lucidx.system.app.dto.OpenApiRoutePageQuery;
import com.lucidx.system.app.dto.OpenApiRouteSyncCmd;
import com.lucidx.system.app.dto.OpenApiRouteUpdateCmd;
import com.lucidx.system.app.service.ApiKeySyncService;
import com.lucidx.system.app.service.OpenApiRouteService;
import com.lucidx.system.app.vo.OpenApiRouteSyncResultVO;
import com.lucidx.system.app.vo.OpenApiRouteVO;
import com.lucidx.system.app.vo.RouteSyncErrorVO;
import com.lucidx.system.domain.gateway.ApisixAdminPort;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.domain.model.value.ApisixManagedRoute;
import com.lucidx.system.domain.model.value.ApisixRouteSpec;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 全局 OpenAPI 路由用例实现。
 */
@Service
public class OpenApiRouteServiceImpl implements OpenApiRouteService {

    private final OpenApiRouteGateway routeGateway;
    private final ApisixAdminPort apisixAdmin;
    private final ApiKeySyncService syncService;

    public OpenApiRouteServiceImpl(OpenApiRouteGateway routeGateway, ApisixAdminPort apisixAdmin,
                                   ApiKeySyncService syncService) {
        this.routeGateway = routeGateway;
        this.apisixAdmin = apisixAdmin;
        this.syncService = syncService;
    }

    @Override
    public PageResult<OpenApiRouteVO> page(OpenApiRoutePageQuery query) {
        PageResult<OpenApiRoute> page = routeGateway.page(query.getKeyword(), query.getStatus(),
                query.getPageNum(), query.getPageSize());
        return PageResult.of(page.records().stream().map(OpenApiRouteServiceImpl::toVO).toList(),
                page.total(), page.pageNum(), page.pageSize());
    }

    @Override
    @Transactional
    public Long create(OpenApiRouteCreateCmd cmd) {
        String routeKey = cmd.getRouteKey().trim();
        if (routeGateway.existsByRouteKey(routeKey, null)) {
            throw new ServiceException(ErrorCode.CONFLICT, "路由标识已存在: " + routeKey);
        }
        OpenApiRoute route = OpenApiRoute.create(IdGenerator.nextId(), routeKey, cmd.getRouteName(),
                cmd.getModule(), cmd.getHttpMethod(), cmd.getUri(), cmd.getHosts(), cmd.getUpstreamNodes(),
                cmd.getHostHeader(), cmd.getAclEnabled() == null || cmd.getAclEnabled(), cmd.getRemark());
        routeGateway.insert(route);
        return route.getId();
    }

    @Override
    @Transactional
    public void update(OpenApiRouteUpdateCmd cmd) {
        OpenApiRoute route = require(cmd.getId());
        if (!route.getRouteKey().equals(cmd.getRouteKey() == null ? "" : cmd.getRouteKey().trim())) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "路由标识不可修改");
        }
        OpenApiRoute updated = route.update(cmd.getRouteName(), cmd.getModule(), cmd.getHttpMethod(),
                cmd.getUri(), cmd.getHosts(), cmd.getUpstreamNodes(), cmd.getHostHeader(),
                cmd.getAclEnabled() == null || cmd.getAclEnabled(), cmd.getRemark());
        routeGateway.update(updated);
    }

    @Override
    @Transactional
    public void delete(long id) {
        OpenApiRoute route = require(id);
        // 立即停用 APISIX 路由，避免本地删除后到下一次同步前仍被调用
        apisixAdmin.disableRoute(route.apisixRouteId());
        routeGateway.deleteById(id);
    }

    @Override
    public OpenApiRouteSyncResultVO sync(OpenApiRouteSyncCmd cmd) {
        if (cmd == null || !cmd.isConfirmAcl()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                    "必须确认已知晓：启用 ACL 后未授权 AppKey 将无法调用对应接口");
        }
        apisixAdmin.preflight();

        List<OpenApiRoute> routes = routeGateway.listAll();
        Map<String, ApisixManagedRoute> managedBefore = new LinkedHashMap<>();
        for (ApisixManagedRoute managed : apisixAdmin.listManagedRoutes()) {
            managedBefore.put(managed.id(), managed);
        }
        Set<String> tableRouteIds = routes.stream().map(OpenApiRoute::apisixRouteId).collect(Collectors.toSet());

        OpenApiRouteSyncResultVO result = new OpenApiRouteSyncResultVO();
        result.setTotal(routes.size());
        result.setCleanup(cmd.isCleanup());
        result.setSyncedAt(OffsetDateTime.now());

        for (OpenApiRoute route : routes) {
            OffsetDateTime now = OffsetDateTime.now();
            try {
                if (route.activeForSync()) {
                    ApisixRouteSpec spec = new ApisixRouteSpec(route.apisixRouteId(), route.getRouteKey(),
                            route.getRouteName(), route.getHttpMethod(), route.getUri(), route.getHosts(),
                            route.getUpstreamNodes(), route.getHostHeader(), route.isAclEnabled());
                    apisixAdmin.upsertRoute(spec);
                    routeGateway.updateSyncStatus(route.getId(), "SYNCED", null, now);
                    if (managedBefore.containsKey(route.apisixRouteId())) {
                        result.setUpdatedCount(result.getUpdatedCount() + 1);
                    } else {
                        result.setCreatedCount(result.getCreatedCount() + 1);
                    }
                } else {
                    apisixAdmin.disableRoute(route.apisixRouteId());
                    routeGateway.updateSyncStatus(route.getId(), "SYNCED",
                            "路由已停用：状态为 DISABLED 或未启用 ACL", now);
                    result.setDisabledCount(result.getDisabledCount() + 1);
                }
            } catch (RuntimeException e) {
                String message = truncate(e.getMessage());
                routeGateway.updateSyncStatus(route.getId(), "FAILED", message, now);
                result.setFailedCount(result.getFailedCount() + 1);
                result.getErrors().add(error(route.getRouteKey(), message));
            }
        }

        if (cmd.isCleanup()) {
            for (ApisixManagedRoute managed : managedBefore.values()) {
                if (tableRouteIds.contains(managed.id())) {
                    continue;
                }
                try {
                    apisixAdmin.deleteRoute(managed.id());
                    result.setDeletedCount(result.getDeletedCount() + 1);
                } catch (RuntimeException e) {
                    result.setFailedCount(result.getFailedCount() + 1);
                    result.getErrors().add(error(managed.routeKey().isBlank() ? managed.id() : managed.routeKey(),
                            truncate(e.getMessage())));
                }
            }
        }

        // 路由停用/删除后立刻重算消费者标签，确保有效路由集合同步收紧
        syncService.resyncAll();
        return result;
    }

    public static OpenApiRouteVO toVO(OpenApiRoute route) {
        OpenApiRouteVO vo = new OpenApiRouteVO();
        vo.setId(route.getId());
        vo.setRouteKey(route.getRouteKey());
        vo.setRouteName(route.getRouteName());
        vo.setModule(route.getModule());
        vo.setHttpMethod(route.getHttpMethod());
        vo.setUri(route.getUri());
        vo.setHosts(route.getHosts());
        vo.setUpstreamNodes(route.getUpstreamNodes());
        vo.setHostHeader(route.getHostHeader());
        vo.setAclEnabled(route.isAclEnabled());
        vo.setStatus(route.getStatus());
        vo.setRemark(route.getRemark());
        vo.setSyncStatus(route.getSyncStatus());
        vo.setSyncMessage(route.getSyncMessage());
        vo.setLastSyncAt(route.getLastSyncAt());
        vo.setVersion(route.getVersion());
        vo.setCreatedAt(route.getCreatedAt());
        vo.setUpdatedAt(route.getUpdatedAt());
        return vo;
    }

    private OpenApiRoute require(long id) {
        return routeGateway.findById(id)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "API 路由不存在或已删除: " + id));
    }

    private RouteSyncErrorVO error(String routeKey, String message) {
        RouteSyncErrorVO error = new RouteSyncErrorVO();
        error.setRouteKey(routeKey);
        error.setMessage(message);
        return error;
    }

    private String truncate(String message) {
        if (message == null || message.isBlank()) {
            return "同步失败";
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }
}

