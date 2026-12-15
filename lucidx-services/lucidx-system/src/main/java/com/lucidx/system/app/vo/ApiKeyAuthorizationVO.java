package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 某 AppKey 的 API 授权视图。
 */
@Data
public class ApiKeyAuthorizationVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long bindId;

    private List<Long> authorizedRouteIds;

    private List<OpenApiRouteVO> routes;
}
