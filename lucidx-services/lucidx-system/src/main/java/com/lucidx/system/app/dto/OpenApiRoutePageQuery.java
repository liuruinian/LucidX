package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * OpenAPI 路由分页查询入参。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class OpenApiRoutePageQuery extends PageQuery {

    private static final long serialVersionUID = 1L;

    private String keyword;

    private String status;
}
