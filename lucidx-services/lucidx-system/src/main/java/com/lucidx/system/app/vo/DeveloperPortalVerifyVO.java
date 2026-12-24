package com.lucidx.system.app.vo;

import java.util.List;
import java.util.Map;

/** 开发者门户调用验证结果。 */
public record DeveloperPortalVerifyVO(String routeKey, int status, long elapsedMs,
		Map<String, List<String>> headers, String body, String curl) {

	@Override
	public String toString() {
		return "DeveloperPortalVerifyVO[routeKey=" + this.routeKey + ", status=" + this.status + "]";
	}
}
