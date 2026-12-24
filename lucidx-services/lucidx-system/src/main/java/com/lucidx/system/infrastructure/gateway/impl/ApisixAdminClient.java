package com.lucidx.system.infrastructure.gateway.impl;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.config.ApiKeyProperties;
import com.lucidx.system.domain.gateway.ApisixAdminPort;
import com.lucidx.system.domain.model.value.ApisixManagedRoute;
import com.lucidx.system.domain.model.value.ApisixRouteSpec;
import com.lucidx.system.domain.model.value.UpstreamNode;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/** 对接 APISIX Admin API，只有完整、可验证的路由列表可以用于清理。 */
@Component
public class ApisixAdminClient implements ApisixAdminPort {

	public static final String MANAGED_LABEL = "lucidx-managed";

	public static final String ROUTE_KEY_LABEL = "lucidx-route-key";

	private static final int PAGE_SIZE = 500;

	private static final int MAX_ROUTES = 50_000;

	private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_:@.-]{1,128}");

	private static final Pattern ROUTE_KEY = Pattern.compile("[a-z][a-z0-9_]{1,63}");

	private static final String CONSUMERS = "/apisix/admin/consumers";

	private static final String ROUTES = "/apisix/admin/routes";

	private final URI endpoint;

	private final String adminKey;

	private final ObjectMapper objectMapper;

	private final ApisixHttpTransport transport;

	public ApisixAdminClient(ApiKeyProperties properties, ObjectMapper objectMapper,
			ApisixHttpTransport transport) {
		this.endpoint = properties.adminEndpoint();
		this.adminKey = properties.getApisixAdminKey() == null ? "" : properties.getApisixAdminKey().trim();
		this.objectMapper = objectMapper;
		this.transport = transport;
	}

	@Override
	public void preflight() {
		JsonNode root = page(1, 10);
		JsonNode list = root.path("list");
		JsonNode total = root.path("total");
		if (!list.isArray() && !(total.isIntegralNumber() && total.intValue() == 0
				&& list.isObject() && list.size() == 0)) {
			throw invalidList();
		}
	}

	@Override
	public void upsertConsumer(String appKey, Map<String, String> labels) {
		Map<String, Object> body = Map.of("username", segment(appKey),
			"desc", "LucidX API-Key " + appKey, "labels", labels);
		exchange(HttpMethod.PUT, CONSUMERS, body, false);
	}

	@Override
	public void upsertCredential(String appKey, String secretKey) {
		Map<String, String> hmac = Map.of("key_id", appKey, "secret_key", secretKey);
		exchange(HttpMethod.PUT, credentialPath(appKey), Map.of("plugins", Map.of("hmac-auth", hmac)), false);
	}

	@Override
	public void deleteCredential(String appKey) {
		exchange(HttpMethod.DELETE, credentialPath(appKey), Map.of(), true);
	}

	@Override
	public void deleteConsumer(String appKey) {
		exchange(HttpMethod.DELETE, CONSUMERS + "/" + segment(appKey), Map.of(), true);
	}

	@Override
	public void upsertRoute(ApisixRouteSpec spec) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("name", spec.routeName());
		body.put("desc", "LucidX managed OpenAPI route " + spec.routeKey());
		body.put("uri", spec.uri());
		body.put("methods", List.of(spec.method()));
		body.put("status", spec.aclEnabled() ? 1 : 0);
		if (spec.hosts() != null && !spec.hosts().isEmpty()) {
			body.put("hosts", spec.hosts());
		}

		Map<String, Object> plugins = new LinkedHashMap<>();
		plugins.put("hmac-auth", Map.of());
		Map<String, Object> acl = new LinkedHashMap<>();
		acl.put("allow_labels", Map.of("ak_routes", List.of(spec.routeKey())));
		acl.put("rejected_code", 403);
		acl.put("rejected_msg", "API Key is not authorized for this route");
		plugins.put("acl", acl);
		plugins.put("prometheus", Map.of());
		body.put("plugins", plugins);

		Map<String, Object> upstream = new LinkedHashMap<>();
		upstream.put("type", "roundrobin");
		upstream.put("scheme", "http");
		Map<String, Integer> nodes = new LinkedHashMap<>();
		for (UpstreamNode node : spec.upstreamNodes()) {
			nodes.merge(node.nodeKey(), node.weight(), Integer::sum);
		}
		upstream.put("nodes", nodes);
		if (spec.hostHeader() != null && !spec.hostHeader().isBlank()) {
			upstream.put("pass_host", "rewrite");
			upstream.put("upstream_host", spec.hostHeader());
		}
		else {
			upstream.put("pass_host", "pass");
		}
		body.put("upstream", upstream);

		Map<String, String> labels = new LinkedHashMap<>();
		labels.put(MANAGED_LABEL, "true");
		labels.put(ROUTE_KEY_LABEL, spec.routeKey());
		body.put("labels", labels);

		exchange(HttpMethod.PUT, ROUTES + "/" + segment(spec.routeId()), body, false);
	}

	@Override
	public void disableRoute(String routeId) {
		exchange(HttpMethod.PATCH, ROUTES + "/" + segment(routeId), Map.of("status", 0), true);
	}

	@Override
	public void deleteRoute(String routeId) {
		exchange(HttpMethod.DELETE, ROUTES + "/" + segment(routeId), Map.of(), true);
	}

	@Override
	public List<ApisixManagedRoute> listManagedRoutes() {
		List<ApisixManagedRoute> managed = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		int total = -1;
		for (int number = 1; number <= MAX_ROUTES / PAGE_SIZE; number++) {
			JsonNode root = page(number, PAGE_SIZE);
			JsonNode count = root.path("total");
			JsonNode list = root.path("list");
			if (count.isIntegralNumber() && count.intValue() == 0
					&& (list.isArray() || list.isObject())) {
				return List.of();
			}
			if (!count.isIntegralNumber() || !count.canConvertToInt()
					|| (!list.isArray() && !(count.intValue() == 0 && list.isObject() && list.size() == 0))) {
				throw invalidList();
			}
			int current = count.intValue();
			if (current < 0 || current > MAX_ROUTES || (total >= 0 && total != current)
					|| list.size() != Math.min(PAGE_SIZE, current - seen.size())) {
				throw invalidList();
			}
			total = current;
			for (JsonNode item : list) {
				includeRoute(item.path("value"), seen, managed);
			}
			if (seen.size() == total) {
				return List.copyOf(managed);
			}
		}
		throw invalidList();
	}

	private static void includeRoute(JsonNode value, Set<String> seen, List<ApisixManagedRoute> managed) {
		String id = value.path("id").asString("");
		if (id.isBlank() || id.length() > 128 || !seen.add(id)) {
			throw invalidList();
		}
		JsonNode labels = value.path("labels");
		if (!"true".equals(labels.path(MANAGED_LABEL).asString(""))) {
			return;
		}
		String routeKey = labels.path(ROUTE_KEY_LABEL).asString("");
		if (!ROUTE_KEY.matcher(routeKey).matches() || !id.equals("lucidx_" + routeKey)) {
			throw invalidList();
		}
		managed.add(new ApisixManagedRoute(id, routeKey));
	}

	private JsonNode page(int page, int size) {
		String json = exchange(HttpMethod.GET, ROUTES + "?page=" + page + "&page_size=" + size,
			Map.of(), false);
		try {
			JsonNode root = this.objectMapper.readTree(json);
			if (root == null || !root.isObject()) {
				throw invalidList();
			}
			return root;
		}
		catch (JacksonException invalid) {
			throw new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "APISIX 响应格式无效",
				ApisixHttpTransport.safeCause(invalid));
		}
	}

	private String exchange(HttpMethod method, String path, Map<String, ?> payload, boolean allowMissing) {
		if (this.adminKey.isBlank()) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "未配置 APISIX_ADMIN_KEY");
		}
		byte[] body;
		try {
			body = payload.isEmpty() ? new byte[0] : this.objectMapper.writeValueAsBytes(payload);
		}
		catch (JacksonException invalid) {
			throw new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "APISIX 请求编码失败",
				ApisixHttpTransport.safeCause(invalid));
		}
		Map<String, String> headers = Map.of("X-API-KEY", this.adminKey, "Content-Type", "application/json");
		ApisixHttpTransport.Reply reply = this.transport.exchange(
			method, ApiKeyProperties.target(this.endpoint, path), headers, body, true);
		if ((reply.status() >= 200 && reply.status() < 300) || (allowMissing && reply.status() == 404)) {
			return reply.body();
		}
		String status = "HTTP " + reply.status();
		throw new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "APISIX 管理请求失败 " + status,
			new IOException(status));
	}

	private static ServiceException invalidList() {
		return new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "APISIX 路由列表无效或不完整",
			new IOException("Invalid route page"));
	}

	private static String credentialPath(String appKey) {
		return CONSUMERS + "/" + segment(appKey) + "/credentials/lucidx-hmac-" + appKey;
	}

	private static String segment(String value) {
		if (!SAFE_ID.matcher(value).matches() || value.equals("..") || value.equals(".")) {
			throw ServiceException.paramInvalid("APISIX 资源标识无效");
		}
		return value;
	}

}
