package com.lucidx.system.domain.model.value;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** APISIX 网关调试响应。 */
public record GatewayDebugResponse(int status, long elapsedMs, Map<String, List<String>> headers,
		String body) {

	public GatewayDebugResponse {
		Map<String, List<String>> copy = new HashMap<>();
		headers.forEach((name, values) -> copy.put(name, List.copyOf(values)));
		headers = Map.copyOf(copy);
	}

	@Override
	public String toString() {
		return "GatewayDebugResponse[status=" + this.status + "]";
	}
}
