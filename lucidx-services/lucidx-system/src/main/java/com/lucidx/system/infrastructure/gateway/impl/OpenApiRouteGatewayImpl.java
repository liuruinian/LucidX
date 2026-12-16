package com.lucidx.system.infrastructure.gateway.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.infrastructure.dataobject.OpenApiRouteDO;
import com.lucidx.system.infrastructure.mapper.ApiKeyRouteMapper;
import com.lucidx.system.infrastructure.mapper.OpenApiRouteMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 全局 OpenAPI 路由持久化适配器。
 */
@Component
public class OpenApiRouteGatewayImpl implements OpenApiRouteGateway {

    private final OpenApiRouteMapper routeMapper;
    private final ApiKeyRouteMapper apiKeyRouteMapper;
    private final OpenApiRouteConverter converter;

    public OpenApiRouteGatewayImpl(OpenApiRouteMapper routeMapper, ApiKeyRouteMapper apiKeyRouteMapper,
                                   OpenApiRouteConverter converter) {
        this.routeMapper = routeMapper;
        this.apiKeyRouteMapper = apiKeyRouteMapper;
        this.converter = converter;
    }

    @Override
    public Optional<OpenApiRoute> findById(long id) {
        return Optional.ofNullable(routeMapper.selectById(id)).map(converter::toDomain);
    }

    @Override
    public PageResult<OpenApiRoute> page(String keyword, String status, int pageNum, int pageSize) {
        Page<OpenApiRouteDO> page = routeMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<OpenApiRouteDO>lambdaQuery()
                        .and(keyword != null && !keyword.isBlank(), wrapper -> wrapper
                                .apply("lower(route_key) like lower({0})", "%" + keyword + "%")
                                .or()
                                .apply("lower(route_name) like lower({0})", "%" + keyword + "%")
                                .or()
                                .apply("lower(uri) like lower({0})", "%" + keyword + "%"))
                        .eq(status != null && !status.isBlank(), OpenApiRouteDO::getStatus, status)
                        .orderByDesc(OpenApiRouteDO::getUpdatedAt));
        List<OpenApiRoute> records = page.getRecords().stream().map(converter::toDomain).toList();
        return PageResult.of(records, page.getTotal(), pageNum, pageSize);
    }

    @Override
    public List<OpenApiRoute> listAll() {
        return routeMapper.selectList(Wrappers.<OpenApiRouteDO>lambdaQuery()
                        .orderByAsc(OpenApiRouteDO::getRouteKey))
                .stream().map(converter::toDomain).toList();
    }

    @Override
    public List<OpenApiRoute> listActive() {
        return routeMapper.selectList(Wrappers.<OpenApiRouteDO>lambdaQuery()
                        .eq(OpenApiRouteDO::getStatus, "ACTIVE")
                        .orderByAsc(OpenApiRouteDO::getModule)
                        .orderByAsc(OpenApiRouteDO::getRouteKey))
                .stream().map(converter::toDomain).toList();
    }

    @Override
    public boolean existsByRouteKey(String routeKey, Long excludeId) {
        return routeMapper.exists(Wrappers.<OpenApiRouteDO>lambdaQuery()
                .eq(OpenApiRouteDO::getRouteKey, routeKey)
                .ne(excludeId != null, OpenApiRouteDO::getId, excludeId));
    }

    @Override
    public void insert(OpenApiRoute route) {
        try {
            routeMapper.insert(converter.toDataObject(route));
        } catch (DuplicateKeyException e) {
            throw new ServiceException(ErrorCode.CONFLICT, "路由标识已存在: " + route.getRouteKey());
        }
    }

    @Override
    public void update(OpenApiRoute route) {
        OpenApiRouteDO patch = converter.toDataObject(route);
        patch.setVersion(null);
        if (route.getHosts().isEmpty()) {
            patch.setHosts(null);
        }
        int rows = routeMapper.update(patch, Wrappers.<OpenApiRouteDO>lambdaUpdate()
                .eq(OpenApiRouteDO::getId, route.getId())
                .eq(OpenApiRouteDO::getVersion, route.getVersion())
                .set(route.getHosts().isEmpty(), OpenApiRouteDO::getHosts, null)
                .setSql("version = version + 1"));
        if (rows == 0) {
            throw new ServiceException(ErrorCode.CONFLICT, "API 路由已被其他操作修改，请刷新后重试");
        }
    }

    @Override
    @Transactional
    public void deleteById(long id) {
        int rows = routeMapper.deleteById(id);
        if (rows == 0) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "API 路由不存在或已删除: " + id);
        }
        apiKeyRouteMapper.deleteByRouteId(id);
    }

    @Override
    public void updateSyncStatus(long id, String syncStatus, String message, OffsetDateTime at) {
        routeMapper.update(null, Wrappers.<OpenApiRouteDO>lambdaUpdate()
                .eq(OpenApiRouteDO::getId, id)
                .set(OpenApiRouteDO::getSyncStatus, syncStatus)
                .set(OpenApiRouteDO::getSyncMessage, message)
                .set(OpenApiRouteDO::getLastSyncAt, at));
    }
}

