package com.lucidx.system.app.service.impl;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

	@Override
	public PageResult<OpenApiRouteVO> page(OpenApiRoutePageQuery query) {
		PageResult<OpenApiRoute> page = this.routeGateway.page(query.getKeyword(), query.getStatus(),
			query.getPageNum(), query.getPageSize(), query.getOrderBy(), query.getOrderDirection());
		return PageResult.of(page.records().stream().map(OpenApiRouteServiceImpl::toVO).toList(),
			page.total(), page.pageNum(), page.pageSize());
	}

	@Override
	@Transactional
	public Long create(OpenApiRouteCreateCmd cmd) {
		String routeKey = cmd.getRouteKey().trim();
		if (this.routeGateway.existsByRouteKey(routeKey, null)) {
			throw new ServiceException(ErrorCode.CONFLICT, "路由标识已存在: " + routeKey);
		}
		OpenApiRoute route = OpenApiRoute.create(IdGenerator.nextId(), routeKey, cmd.getRouteName(),
			cmd.getModule(), cmd.getHttpMethod(), cmd.getUri(), cmd.getHosts(), cmd.getUpstreamNodes(),
			cmd.getHostHeader(), cmd.getAclEnabled() == null || cmd.getAclEnabled(), cmd.getRemark());
		this.routeGateway.insert(route);
		return route.getId();
	}

	@Override
	@Transactional
	public void update(OpenApiRouteUpdateCmd cmd) {
		OpenApiRoute route = require(cmd.getId());
		checkVersion(route, cmd.getExpectedVersion());
		if (!route.getRouteKey().equals(cmd.getRouteKey() == null ? "" : cmd.getRouteKey().trim())) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "路由标识不可修改");
		}
		OpenApiRoute updated = route.update(cmd.getRouteName(), cmd.getModule(), cmd.getHttpMethod(),
			cmd.getUri(), cmd.getHosts(), cmd.getUpstreamNodes(), cmd.getHostHeader(),
			cmd.getAclEnabled() == null || cmd.getAclEnabled(), cmd.getRemark());
		this.routeGateway.update(updated);
	}

	@Override
	public void delete(long id) {
		delete(id, null);
	}

	@Override
	public void delete(long id, long expectedVersion) {
		delete(id, Long.valueOf(expectedVersion));
	}

	private void delete(long id, @Nullable Long expectedVersion) {
		OpenApiRoute route = require(id);
		checkVersion(route, expectedVersion);
		// 立即停用 APISIX 路由，避免本地删除后到下一次同步前仍被调用
		this.apisixAdmin.disableRoute(route.apisixRouteId());
		this.routeGateway.deleteById(id);
	}

	@Override
	public OpenApiRouteSyncResultVO sync(OpenApiRouteSyncCmd cmd) {
		if (cmd == null || !cmd.isConfirmAcl()) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED,
				"必须确认已知晓：启用 ACL 后未授权 AppKey 将无法调用对应接口");
		}
		this.apisixAdmin.preflight();

		List<OpenApiRoute> routes = this.routeGateway.listAll();
		Map<String, ApisixManagedRoute> managedBefore = new LinkedHashMap<>();
		for (ApisixManagedRoute managed : this.apisixAdmin.listManagedRoutes()) {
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
					this.apisixAdmin.upsertRoute(spec);
					this.routeGateway.updateSyncStatus(route.getId(), "SYNCED", null, now);
					if (managedBefore.containsKey(route.apisixRouteId())) {
						result.setUpdatedCount(result.getUpdatedCount() + 1);
					}
					else {
						result.setCreatedCount(result.getCreatedCount() + 1);
					}
				}
				else {
					this.apisixAdmin.disableRoute(route.apisixRouteId());
					this.routeGateway.updateSyncStatus(route.getId(), "SYNCED",
						"路由已停用：状态为 DISABLED 或未启用 ACL", now);
					result.setDisabledCount(result.getDisabledCount() + 1);
				}
			}
			catch (RuntimeException exception) {
				String message = failureMessage(exception);
				this.routeGateway.updateSyncStatus(route.getId(), "FAILED", message, now);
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
					this.apisixAdmin.deleteRoute(managed.id());
					result.setDeletedCount(result.getDeletedCount() + 1);
				}
				catch (RuntimeException exception) {
					result.setFailedCount(result.getFailedCount() + 1);
					result.getErrors().add(error(managed.routeKey().isBlank() ? managed.id() : managed.routeKey(),
						failureMessage(exception)));
				}
			}
		}

		// 路由停用/删除后立刻重算消费者标签，确保有效路由集合同步收紧
		this.syncService.resyncAll();
		return result;
	}

	private OpenApiRoute require(long id) {
		return this.routeGateway.findById(id)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "API 路由不存在或已删除: " + id));
	}

	private static void checkVersion(OpenApiRoute route, @Nullable Long expectedVersion) {
		if (expectedVersion != null && expectedVersion.longValue() != route.getVersion()) {
			throw new ServiceException(ErrorCode.CONFLICT, "API 路由已被其他操作修改，请刷新后重试");
		}
	}

	private RouteSyncErrorVO error(String routeKey, String message) {
		RouteSyncErrorVO error = new RouteSyncErrorVO();
		error.setRouteKey(routeKey);
		error.setMessage(message);
		return error;
	}

	private static String failureMessage(RuntimeException failure) {
		return failure instanceof ServiceException ? "APISIX 管理请求失败" : "路由同步失败";
	}

}
