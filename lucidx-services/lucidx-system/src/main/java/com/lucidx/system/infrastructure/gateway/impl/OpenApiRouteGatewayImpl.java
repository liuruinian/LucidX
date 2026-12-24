package com.lucidx.system.infrastructure.gateway.impl;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
import org.jspecify.annotations.Nullable;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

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
		return Optional.ofNullable(this.routeMapper.selectById(id)).map(this.converter::toDomain);
	}

	@Override
	public PageResult<OpenApiRoute> page(String keyword, String status, int pageNum, int pageSize,
			@Nullable String orderBy, @Nullable String orderDirection) {
		LambdaQueryWrapper<OpenApiRouteDO> wrapper = Wrappers.<OpenApiRouteDO>lambdaQuery()
				.and(keyword != null && !keyword.isBlank(), query -> query
					.apply("lower(route_key) like lower({0})", "%" + keyword + "%")
					.or()
					.apply("lower(route_name) like lower({0})", "%" + keyword + "%")
					.or()
					.apply("lower(uri) like lower({0})", "%" + keyword + "%"))
				.eq(status != null && !status.isBlank(), OpenApiRouteDO::getStatus, status)
				;
		applyOrder(wrapper, orderBy, orderDirection);
		Page<OpenApiRouteDO> page = this.routeMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
		List<OpenApiRoute> records = page.getRecords().stream().map(this.converter::toDomain).toList();
		return PageResult.of(records, page.getTotal(), pageNum, pageSize);
	}

	private void applyOrder(LambdaQueryWrapper<OpenApiRouteDO> wrapper, @Nullable String orderBy,
			@Nullable String orderDirection) {
		String field = orderBy == null ? "" : orderBy.trim().toLowerCase(Locale.ROOT);
		boolean desc = "DESC".equalsIgnoreCase(orderDirection);
		switch (field) {
			case "route_key" -> order(wrapper, desc, OpenApiRouteDO::getRouteKey);
			case "route_name" -> order(wrapper, desc, OpenApiRouteDO::getRouteName);
			case "module" -> order(wrapper, desc, OpenApiRouteDO::getModule);
			case "http_method" -> order(wrapper, desc, OpenApiRouteDO::getHttpMethod);
			case "uri" -> order(wrapper, desc, OpenApiRouteDO::getUri);
			case "status" -> order(wrapper, desc, OpenApiRouteDO::getStatus);
			case "sync_status" -> order(wrapper, desc, OpenApiRouteDO::getSyncStatus);
			case "created_at" -> order(wrapper, desc, OpenApiRouteDO::getCreatedAt);
			case "updated_at" -> order(wrapper, desc, OpenApiRouteDO::getUpdatedAt);
			default -> wrapper.orderByDesc(OpenApiRouteDO::getUpdatedAt);
		}
		wrapper.orderByDesc(OpenApiRouteDO::getId);
	}

	private void order(LambdaQueryWrapper<OpenApiRouteDO> wrapper, boolean desc,
			com.baomidou.mybatisplus.core.toolkit.support.SFunction<OpenApiRouteDO, ?> column) {
		if (desc) {
			wrapper.orderByDesc(column);
		}
		else {
			wrapper.orderByAsc(column);
		}
	}

	@Override
	public List<OpenApiRoute> listAll() {
		return this.routeMapper.selectList(Wrappers.<OpenApiRouteDO>lambdaQuery()
				.orderByAsc(OpenApiRouteDO::getRouteKey))
			.stream().map(this.converter::toDomain).toList();
	}

	@Override
	public List<OpenApiRoute> listActive() {
		return this.routeMapper.selectList(Wrappers.<OpenApiRouteDO>lambdaQuery()
				.eq(OpenApiRouteDO::getStatus, "ACTIVE")
				.orderByAsc(OpenApiRouteDO::getModule)
				.orderByAsc(OpenApiRouteDO::getRouteKey))
			.stream().map(this.converter::toDomain).toList();
	}

	@Override
	public boolean existsByRouteKey(String routeKey, Long excludeId) {
		return this.routeMapper.exists(Wrappers.<OpenApiRouteDO>lambdaQuery()
			.eq(OpenApiRouteDO::getRouteKey, routeKey)
			.ne(excludeId != null, OpenApiRouteDO::getId, excludeId));
	}

	@Override
	public void insert(OpenApiRoute route) {
		try {
			this.routeMapper.insert(this.converter.toDataObject(route));
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT, "路由标识已存在: " + route.getRouteKey(), failure);
		}
	}

	@Override
	public void update(OpenApiRoute route) {
		OpenApiRouteDO patch = this.converter.toDataObject(route);
		patch.setVersion(null);
		if (route.getHosts().isEmpty()) {
			patch.setHosts(null);
		}
		int rows = this.routeMapper.update(patch, Wrappers.<OpenApiRouteDO>lambdaUpdate()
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
		int rows = this.routeMapper.deleteById(id);
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "API 路由不存在或已删除: " + id);
		}
		this.apiKeyRouteMapper.deleteByRouteId(id);
	}

	@Override
	public void updateSyncStatus(long id, String syncStatus, String message, OffsetDateTime at) {
		this.routeMapper.update(null, Wrappers.<OpenApiRouteDO>lambdaUpdate()
			.eq(OpenApiRouteDO::getId, id)
			.set(OpenApiRouteDO::getSyncStatus, syncStatus)
			.set(OpenApiRouteDO::getSyncMessage, message)
			.set(OpenApiRouteDO::getLastSyncAt, at));
	}
}
