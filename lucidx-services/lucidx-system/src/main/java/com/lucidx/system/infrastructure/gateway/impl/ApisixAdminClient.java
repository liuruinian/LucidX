package com.lucidx.system.infrastructure.gateway.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.ApisixAdminPort;
import com.lucidx.system.domain.model.value.ApisixManagedRoute;
import com.lucidx.system.domain.model.value.ApisixRouteSpec;
import com.lucidx.system.domain.model.value.UpstreamNode;
import com.lucidx.system.infrastructure.config.ApiKeyProperties;
import org.springframework.http.MediaType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * APISIX Admin API 客户端。
 *
 * <p>只负责协议转换与错误翻译，业务判定由 app 层完成。</p>
 */
@Component
public class ApisixAdminClient implements ApisixAdminPort {

    public static final String MANAGED_LABEL = "lucidx-managed";
    public static final String ROUTE_KEY_LABEL = "lucidx-route-key";

    private final ApiKeyProperties properties;
    private final RestClient client;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    public ApisixAdminClient(ApiKeyProperties properties) {
        this(properties, new com.fasterxml.jackson.databind.ObjectMapper());
    }

    @Autowired
    public ApisixAdminClient(ApiKeyProperties properties,
                             com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        String baseUrl = properties.getApisixAdminUrl() == null ? "" : properties.getApisixAdminUrl().trim();
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String adminKey = properties.getApisixAdminKey() == null ? "" : properties.getApisixAdminKey().trim();
        this.client = RestClient.builder()
            .baseUrl(baseUrl)
            .defaultHeader("X-API-KEY", adminKey)
            .build();
    }

    @Override
    public void preflight() {
        if (properties.getApisixAdminKey() == null || properties.getApisixAdminKey().isBlank()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "未配置 APISIX_ADMIN_KEY");
        }
        try {
            client.get().uri("/apisix/admin/routes?page=1&page_size=10")
                .retrieve().body(String.class);
        } catch (RestClientException e) {
            throw translate("APISIX Admin API 预检失败", e);
        }
    }

    @Override
    public void upsertConsumer(String appKey, Map<String, String> labels) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", appKey);
        body.put("desc", "LucidX API-Key " + appKey);
        body.put("labels", labels);
        execute("写入 APISIX Consumer 失败", () -> client.put()
            .uri("/apisix/admin/consumers")
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve().toBodilessEntity());
    }

    @Override
    public void upsertCredential(String appKey, String secretKey) {
        Map<String, Object> hmac = new LinkedHashMap<>();
        hmac.put("key_id", appKey);
        hmac.put("secret_key", secretKey);
        Map<String, Object> body = Map.of("plugins", Map.of("hmac-auth", hmac));
        execute("写入 APISIX HMAC 凭证失败", () -> client.put()
            .uri("/apisix/admin/consumers/{username}/credentials/{credentialId}",
                appKey, credentialId(appKey))
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve().toBodilessEntity());
    }

    @Override
    public void deleteCredential(String appKey) {
        executeIgnoringNotFound("删除 APISIX HMAC 凭证失败", () -> client.delete()
            .uri("/apisix/admin/consumers/{username}/credentials/{credentialId}",
                appKey, credentialId(appKey))
            .retrieve().toBodilessEntity());
    }

    @Override
    public void deleteConsumer(String appKey) {
        executeIgnoringNotFound("删除 APISIX Consumer 失败", () -> client.delete()
            .uri("/apisix/admin/consumers/{username}", appKey)
            .retrieve().toBodilessEntity());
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
        } else {
            upstream.put("pass_host", "pass");
        }
        body.put("upstream", upstream);

        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(MANAGED_LABEL, "true");
        labels.put(ROUTE_KEY_LABEL, spec.routeKey());
        body.put("labels", labels);

        execute("写入 APISIX 路由失败", () -> client.put()
            .uri("/apisix/admin/routes/{id}", spec.routeId())
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve().toBodilessEntity());
    }

    @Override
    public void disableRoute(String routeId) {
        executeIgnoringNotFound("停用 APISIX 路由失败", () -> client.patch()
            .uri("/apisix/admin/routes/{id}", routeId)
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("status", 0))
            .retrieve().toBodilessEntity());
    }

    @Override
    public void deleteRoute(String routeId) {
        executeIgnoringNotFound("删除 APISIX 路由失败", () -> client.delete()
            .uri("/apisix/admin/routes/{id}", routeId)
            .retrieve().toBodilessEntity());
    }

    @Override
    public List<ApisixManagedRoute> listManagedRoutes() {
        try {
            List<ApisixManagedRoute> result = new ArrayList<>();
            int page = 1;
            int fetched = 0;
            while (true) {
                String payload = client.get()
                    .uri("/apisix/admin/routes?page={page}&page_size=500", page)
                    .retrieve().body(String.class);
                JsonNode root = payload == null ? null : objectMapper.readTree(payload);
                if (root == null) {
                    break;
                }
                JsonNode list = root.path("list");
                if (!list.isArray() || list.isEmpty()) {
                    break;
                }
                for (JsonNode item : list) {
                    fetched++;
                    JsonNode value = item.path("value");
                    JsonNode labels = value.path("labels");
                    if (!"true".equals(labels.path(MANAGED_LABEL).asText())) {
                        continue;
                    }
                    String id = value.path("id").asText();
                    String routeKey = labels.path(ROUTE_KEY_LABEL).asText();
                    if (!id.isBlank()) {
                        result.add(new ApisixManagedRoute(id, routeKey));
                    }
                }
                long total = root.path("total").asLong(-1);
                if (list.size() < 500 || (total >= 0 && fetched >= total)) {
                    break;
                }
                page++;
            }
            return result;
        } catch (RestClientException e) {
            throw translate("读取 APISIX 路由列表失败", e);
        } catch (Exception e) {
            throw new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "读取 APISIX 路由列表失败: " + e.getMessage());
        }
    }

    private String credentialId(String appKey) {
        return "lucidx-hmac-" + appKey;
    }

    private void execute(String message, Runnable action) {
        try {
            action.run();
        } catch (RestClientException e) {
            throw translate(message, e);
        }
    }

    private void executeIgnoringNotFound(String message, Runnable action) {
        try {
            action.run();
        } catch (HttpClientErrorException.NotFound e) {
            // 幂等删除：APISIX 侧已不存在视为成功
        } catch (RestClientException e) {
            throw translate(message, e);
        }
    }

    private ServiceException translate(String prefix, RestClientException e) {
        String detail = e.getMessage();
        if (e instanceof RestClientResponseException responseException) {
            String body = responseException.getResponseBodyAsString();
            if (body != null && !body.isBlank()) {
                detail = "HTTP " + responseException.getStatusCode().value() + " " + body;
            }
        }
        if (detail != null && detail.length() > 400) {
            detail = detail.substring(0, 400);
        }
        return new ServiceException(ErrorCode.REMOTE_CALL_FAILED, prefix + ": " + detail);
    }
}
