package com.lucidx.system.app.vo;

import com.lucidx.system.domain.model.value.UpstreamNode;
import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * OpenAPI 路由 VO。
 */
@Data
public class OpenApiRouteVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String routeKey;

    private String routeName;

    private String module;

    private String httpMethod;

    private String uri;

    private List<String> hosts;

    private List<UpstreamNode> upstreamNodes;

    private String hostHeader;

    private Boolean aclEnabled;

    private String status;

    private String remark;

    private String syncStatus;

    private String syncMessage;

    private OffsetDateTime lastSyncAt;

    private long version;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
