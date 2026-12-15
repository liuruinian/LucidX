package com.lucidx.system.app.service;

import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.ApisixAdminPort;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.domain.model.entity.Tenant;
import com.lucidx.system.domain.model.entity.User;
import com.lucidx.system.domain.model.value.ApiKeyBindRef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * API-Key 访问状态同步：把“有效状态 + 已授权路由码”写入 APISIX Consumer 标签。
 *
 * <p>有效访问要求：密钥启用、已绑定、用户 ACTIVE、租户 ACTIVE 且未过期、路由 ACTIVE 且启用 ACL。
 * 任一不满足时消费者 {@code ak_routes} 写 {@code __none__}，APISIX ACL 直接 403。</p>
 */
@Service
public class ApiKeySyncService {

    public static final String ROUTES_LABEL = "ak_routes";
    public static final String NONE_ROUTE = "__none__";

    private static final Logger log = LoggerFactory.getLogger(ApiKeySyncService.class);

    private final ApiKeyBindGateway bindGateway;
    private final OpenApiRouteGateway routeGateway;
    private final TenantGateway tenantGateway;
    private final UserGateway userGateway;
    private final ApisixAdminPort apisixAdmin;

    @Value("${lucidx.apikey.reconcile-enabled:true}")
    private boolean reconcileEnabled;

    @Value("${lucidx.apikey.apisix-admin-key:}")
    private String apisixAdminKey;

    public ApiKeySyncService(ApiKeyBindGateway bindGateway, OpenApiRouteGateway routeGateway,
                             TenantGateway tenantGateway, UserGateway userGateway,
                             ApisixAdminPort apisixAdmin) {
        this.bindGateway = bindGateway;
        this.routeGateway = routeGateway;
        this.tenantGateway = tenantGateway;
        this.userGateway = userGateway;
        this.apisixAdmin = apisixAdmin;
    }

    /**
     * 计算当前有效的已授权路由码（按 routeKey 排序）。
     */
    public List<String> effectiveRouteKeys(ApiKeyBind bind) {
        if (!bind.activeForAccess()) {
            return List.of();
        }
        Long tenantId = bind.getTenantId() != null ? bind.getTenantId() : TenantContextHolder.tenantId();
        Tenant tenant = tenantGateway.findById(tenantId).orElse(null);
        if (tenant == null || !tenant.active() || tenant.expired(OffsetDateTime.now())) {
            return List.of();
        }
        User user = userGateway.findById(bind.getUserId()).orElse(null);
        if (user == null || !user.active()) {
            return List.of();
        }
        Set<Long> authorized = new LinkedHashSet<>(bindGateway.findAuthorizedRouteIds(bind.getId()));
        if (authorized.isEmpty()) {
            return List.of();
        }
        return routeGateway.listActive().stream()
                .filter(OpenApiRoute::isAclEnabled)
                .filter(route -> authorized.contains(route.getId()))
                .map(OpenApiRoute::getRouteKey)
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    public Map<String, String> buildLabels(ApiKeyBind bind, List<String> effectiveRoutes) {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("lucidx-managed", "true");
        labels.put("lucidx-tenant-id", String.valueOf(bind.getTenantId() != null
                ? bind.getTenantId() : TenantContextHolder.tenantId()));
        labels.put("lucidx-bind-id", String.valueOf(bind.getId()));
        labels.put("lucidx-customer-code", bind.getCustomerCode());
        labels.put(ROUTES_LABEL, effectiveRoutes.isEmpty() ? NONE_ROUTE : String.join(",", effectiveRoutes));
        return labels;
    }

    /**
     * 刷新已有 Consumer 的标签（不改变凭证）。失败时抛出，由调用方决定回滚或标记失败。
     */
    public ApiKeyBind syncBind(ApiKeyBind bind) {
        List<String> effectiveRoutes = effectiveRouteKeys(bind);
        apisixAdmin.upsertConsumer(bind.getAppKey(), buildLabels(bind, effectiveRoutes));
        OffsetDateTime now = OffsetDateTime.now();
        bindGateway.updateSyncStatus(bind.getId(), "SYNCED", null, now);
        return bind.withSyncState("SYNCED", null, now);
    }

    /**
     * 创建 Consumer + HMAC Credential，并写入初始标签。
     */
    public void createConsumer(ApiKeyBind bind, String plaintextSecret) {
        List<String> effectiveRoutes = effectiveRouteKeys(bind);
        Map<String, String> labels = buildLabels(bind, effectiveRoutes);
        apisixAdmin.upsertConsumer(bind.getAppKey(), labels);
        try {
            apisixAdmin.upsertCredential(bind.getAppKey(), plaintextSecret);
        } catch (RuntimeException e) {
            // 补偿：避免留下无凭证的孤儿 Consumer
            try {
                apisixAdmin.deleteConsumer(bind.getAppKey());
            } catch (RuntimeException ignored) {
                // 原始异常更重要
            }
            throw e;
        }
        bindGateway.updateSyncStatus(bind.getId(), "SYNCED", null, OffsetDateTime.now());
    }

    /**
     * 更新副本：同 AppKey 覆盖 HMAC 凭证，并顺带校准标签。
     */
    public void rotateCredential(ApiKeyBind bind, String plaintextSecret) {
        List<String> effectiveRoutes = effectiveRouteKeys(bind);
        apisixAdmin.upsertConsumer(bind.getAppKey(), buildLabels(bind, effectiveRoutes));
        apisixAdmin.upsertCredential(bind.getAppKey(), plaintextSecret);
        bindGateway.updateSyncStatus(bind.getId(), "SYNCED", null, OffsetDateTime.now());
    }

    public void deleteConsumer(ApiKeyBind bind) {
        apisixAdmin.deleteCredential(bind.getAppKey());
        apisixAdmin.deleteConsumer(bind.getAppKey());
    }

    public void resyncByUser(long userId) {
        for (ApiKeyBindRef ref : bindGateway.listRefsByUser(userId)) {
            safeSyncRef(ref);
        }
    }

    public void resyncByTenant(long tenantId) {
        for (ApiKeyBindRef ref : bindGateway.listAllRefs()) {
            if (ref.tenantId() == tenantId) {
                safeSyncRef(ref);
            }
        }
    }

    public void resyncAll() {
        for (ApiKeyBindRef ref : bindGateway.listAllRefs()) {
            safeSyncRef(ref);
        }
    }

    public void safeSyncRef(ApiKeyBindRef ref) {
        LxTenant tenant = LxTenant.of(ref.tenantId(), ref.tenantCode(), IsolationMode.ROW, 0L);
        TenantContextHolder.runWith(tenant, () -> {
            ApiKeyBind bind = bindGateway.findById(ref.id()).orElse(null);
            if (bind == null) {
                return;
            }
            try {
                syncBind(bind);
            } catch (RuntimeException e) {
                bindGateway.updateSyncStatus(bind.getId(), "FAILED", truncate(e.getMessage()),
                        OffsetDateTime.now());
                log.warn("API-Key 消费者同步失败 bindId={} appKey={}: {}", bind.getId(), bind.getAppKey(),
                        e.getMessage());
            }
        });
    }

    @Scheduled(fixedDelayString = "${lucidx.apikey.reconcile-interval-ms:60000}",
            initialDelayString = "${lucidx.apikey.reconcile-initial-delay-ms:30000}")
    public void reconcileScheduled() {
        if (!reconcileEnabled || apisixAdminKey == null || apisixAdminKey.isBlank()) {
            return;
        }
        try {
            resyncAll();
        } catch (RuntimeException e) {
            log.warn("API-Key 定时对账失败: {}", e.getMessage());
        }
    }

    public List<String> authorizedRouteKeys(ApiKeyBind bind) {
        return new ArrayList<>(effectiveRouteKeys(bind));
    }

    private String truncate(String message) {
        if (message == null || message.isBlank()) {
            return "同步失败";
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }
}
