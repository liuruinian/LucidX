package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.infrastructure.dataobject.OpenApiRouteDO;

/**
 * 全局 OpenAPI 路由 Mapper（全局表，已在租户忽略清单）。
 */
public interface OpenApiRouteMapper extends BaseMapper<OpenApiRouteDO> {
}
