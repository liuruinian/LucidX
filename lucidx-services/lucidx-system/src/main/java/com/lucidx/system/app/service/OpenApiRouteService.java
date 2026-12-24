package com.lucidx.system.app.service;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.OpenApiRouteCreateCmd;
import com.lucidx.system.app.dto.OpenApiRoutePageQuery;
import com.lucidx.system.app.dto.OpenApiRouteSyncCmd;
import com.lucidx.system.app.dto.OpenApiRouteUpdateCmd;
import com.lucidx.system.app.vo.OpenApiRouteSyncResultVO;
import com.lucidx.system.app.vo.OpenApiRouteVO;

/**
 * 全局 OpenAPI 路由用例。
 */
public interface OpenApiRouteService {

	PageResult<OpenApiRouteVO> page(OpenApiRoutePageQuery query);

	Long create(OpenApiRouteCreateCmd cmd);

	void update(OpenApiRouteUpdateCmd cmd);

	void delete(long id);

	void delete(long id, long expectedVersion);

	OpenApiRouteSyncResultVO sync(OpenApiRouteSyncCmd cmd);
}
