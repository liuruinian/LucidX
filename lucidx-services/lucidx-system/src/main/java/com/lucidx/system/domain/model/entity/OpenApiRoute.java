package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.value.UpstreamNode;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 全局 OpenAPI 路由配置。
 *
 * <p>路由表只存声明，真正生效由“同步 API 路由”写入 APISIX；同步后的路由一律启用 ACL，
 * 关闭 aclEnabled 的行不会以启用状态同步，避免出现无 ACL 的裸路由。</p>
 */
public class OpenApiRoute {

    private static final Pattern ROUTE_KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{1,63}$");
    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "DELETE", "PATCH");

    private final Long id;
    private final String routeKey;
    private final String routeName;
    private final String module;
    private final String httpMethod;
    private final String uri;
    private final List<String> hosts;
    private final List<UpstreamNode> upstreamNodes;
    private final String hostHeader;
    private final boolean aclEnabled;
    private final String status;
    private final String remark;
    private final String syncStatus;
    private final String syncMessage;
    private final OffsetDateTime lastSyncAt;
    private final long version;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;

    private OpenApiRoute(Long id, String routeKey, String routeName, String module, String httpMethod,
                         String uri, List<String> hosts, List<UpstreamNode> upstreamNodes, String hostHeader,
                         boolean aclEnabled, String status, String remark, String syncStatus,
                         String syncMessage, OffsetDateTime lastSyncAt, long version,
                         OffsetDateTime createdAt, OffsetDateTime updatedAt) {
        this.id = id;
        this.routeKey = routeKey;
        this.routeName = routeName;
        this.module = module;
        this.httpMethod = httpMethod;
        this.uri = uri;
        this.hosts = hosts == null ? List.of() : List.copyOf(hosts);
        this.upstreamNodes = upstreamNodes == null ? List.of() : List.copyOf(upstreamNodes);
        this.hostHeader = hostHeader;
        this.aclEnabled = aclEnabled;
        this.status = status;
        this.remark = remark;
        this.syncStatus = syncStatus;
        this.syncMessage = syncMessage;
        this.lastSyncAt = lastSyncAt;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static OpenApiRoute create(Long id, String routeKey, String routeName, String module,
                                      String httpMethod, String uri, List<String> hosts,
                                      List<UpstreamNode> upstreamNodes, String hostHeader,
                                      boolean aclEnabled, String remark) {
        return new OpenApiRoute(
                Objects.requireNonNull(id, "id 不能为空"),
                normalizeRouteKey(routeKey),
                normalizeRouteName(routeName),
                normalizeOptional(module, "模块", 64),
                normalizeMethod(httpMethod),
                normalizeUri(uri),
                normalizeHosts(hosts),
                normalizeNodes(upstreamNodes),
                normalizeOptional(hostHeader, "上游 Host", 256),
                aclEnabled,
                "ACTIVE",
                normalizeOptional(remark, "备注", 500),
                "PENDING",
                null,
                null,
                0L,
                null,
                null
        );
    }

    public static OpenApiRoute restore(Long id, String routeKey, String routeName, String module,
                                       String httpMethod, String uri, List<String> hosts,
                                       List<UpstreamNode> upstreamNodes, String hostHeader, boolean aclEnabled,
                                       String status, String remark, String syncStatus, String syncMessage,
                                       OffsetDateTime lastSyncAt, long version, OffsetDateTime createdAt,
                                       OffsetDateTime updatedAt) {
        return new OpenApiRoute(id, routeKey, routeName, module, httpMethod, uri, hosts, upstreamNodes,
                hostHeader, aclEnabled, status, remark, syncStatus, syncMessage, lastSyncAt, version,
                createdAt, updatedAt);
    }

    public OpenApiRoute update(String newRouteName, String newModule, String newHttpMethod, String newUri,
                               List<String> newHosts, List<UpstreamNode> newUpstreamNodes,
                               String newHostHeader, boolean newAclEnabled, String newRemark) {
        return new OpenApiRoute(id, routeKey, normalizeRouteName(newRouteName),
                normalizeOptional(newModule, "模块", 64), normalizeMethod(newHttpMethod), normalizeUri(newUri),
                normalizeHosts(newHosts), normalizeNodes(newUpstreamNodes),
                normalizeOptional(newHostHeader, "上游 Host", 256), newAclEnabled, status,
                normalizeOptional(newRemark, "备注", 500), "PENDING", null, null, version,
                createdAt, updatedAt);
    }

    public OpenApiRoute changeStatus(String targetStatus) {
        String normalized = targetStatus == null ? "" : targetStatus.trim().toUpperCase();
        if (!"ACTIVE".equals(normalized) && !"DISABLED".equals(normalized)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "路由状态只能是 ACTIVE 或 DISABLED");
        }
        return new OpenApiRoute(id, routeKey, routeName, module, httpMethod, uri, hosts, upstreamNodes,
                hostHeader, aclEnabled, normalized, remark, "PENDING", null, null, version,
                createdAt, updatedAt);
    }

    public OpenApiRoute withSyncState(String newSyncStatus, String newSyncMessage, OffsetDateTime at) {
        return new OpenApiRoute(id, routeKey, routeName, module, httpMethod, uri, hosts, upstreamNodes,
                hostHeader, aclEnabled, status, remark, newSyncStatus, normalizeSyncMessage(newSyncMessage),
                at, version, createdAt, updatedAt);
    }

    public boolean activeForSync() {
        return "ACTIVE".equals(status) && aclEnabled;
    }

    public String apisixRouteId() {
        return "lucidx_" + routeKey;
    }

    public Long getId() {
        return id;
    }

    public String getRouteKey() {
        return routeKey;
    }

    public String getRouteName() {
        return routeName;
    }

    public String getModule() {
        return module;
    }

    public String getHttpMethod() {
        return httpMethod;
    }

    public String getUri() {
        return uri;
    }

    public List<String> getHosts() {
        return hosts;
    }

    public List<UpstreamNode> getUpstreamNodes() {
        return upstreamNodes;
    }

    public String getHostHeader() {
        return hostHeader;
    }

    public boolean isAclEnabled() {
        return aclEnabled;
    }

    public String getStatus() {
        return status;
    }

    public String getRemark() {
        return remark;
    }

    public String getSyncStatus() {
        return syncStatus;
    }

    public String getSyncMessage() {
        return syncMessage;
    }

    public OffsetDateTime getLastSyncAt() {
        return lastSyncAt;
    }

    public long getVersion() {
        return version;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    private static String normalizeRouteKey(String value) {
        String normalized = value == null ? "" : value.trim();
        if (!ROUTE_KEY_PATTERN.matcher(normalized).matches()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID,
                    "路由标识必须是小写字母开头、仅含小写字母/数字/下划线，长度 2~64");
        }
        return normalized;
    }

    private static String normalizeRouteName(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty() || normalized.length() > 128) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "路由名称不能为空且不超过 128 字符");
        }
        return normalized;
    }

    private static String normalizeMethod(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase();
        if (!METHODS.contains(normalized)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "HTTP 方法只能是 GET/POST/PUT/DELETE/PATCH");
        }
        return normalized;
    }

    private static String normalizeUri(String value) {
        String normalized = value == null ? "" : value.trim();
        if (!normalized.startsWith("/") || normalized.length() > 256) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "路由路径必须以 / 开头且不超过 256 字符");
        }
        return normalized;
    }

    private static List<String> normalizeHosts(List<String> hosts) {
        if (hosts == null) {
            return List.of();
        }
        return hosts.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(host -> !host.isEmpty())
                .distinct()
                .toList();
    }

    private static List<UpstreamNode> normalizeNodes(List<UpstreamNode> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "至少需要一个上游节点");
        }
        return nodes.stream().map(node -> {
            if (node == null || node.host() == null || node.host().isBlank()) {
                throw new ServiceException(ErrorCode.PARAM_INVALID, "上游节点 host 不能为空");
            }
            if (node.port() < 1 || node.port() > 65535) {
                throw new ServiceException(ErrorCode.PARAM_INVALID, "上游节点端口必须在 1~65535");
            }
            if (node.weight() < 1 || node.weight() > 1000) {
                throw new ServiceException(ErrorCode.PARAM_INVALID, "上游节点权重必须在 1~1000");
            }
            return new UpstreamNode(node.host().trim(), node.port(), node.weight());
        }).distinct().toList();
    }

    private static String normalizeOptional(String value, String label, int maxLength) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.length() > maxLength) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, label + "不能超过 " + maxLength + " 字符");
        }
        return normalized;
    }

    private static String normalizeSyncMessage(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim();
        return normalized.length() > 500 ? normalized.substring(0, 500) : normalized;
    }
}
