package com.lucidx.system.app.vo;

/** 开发者门户可调用路由；不暴露上游节点或内部 Host。 */
public record DeveloperPortalRouteVO(String routeKey, String routeName, String module,
		String httpMethod, String uri, boolean aclEnabled, String status, String syncStatus) {
}
