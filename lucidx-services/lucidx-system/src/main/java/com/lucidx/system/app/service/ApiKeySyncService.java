package com.lucidx.system.app.service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.support.ApiKeySecretCipher;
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
import com.lucidx.system.domain.model.value.ApiKeySyncLease;
import com.lucidx.system.domain.model.value.ApiKeySyncLease.Action;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;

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
	private final ApiKeySecretCipher cipher;

	public ApiKeySyncService(ApiKeyBindGateway bindGateway, OpenApiRouteGateway routeGateway,
			TenantGateway tenantGateway, UserGateway userGateway,
			ApisixAdminPort apisixAdmin, ApiKeySecretCipher cipher) {
		this.bindGateway = bindGateway;
		this.routeGateway = routeGateway;
		this.tenantGateway = tenantGateway;
		this.userGateway = userGateway;
		this.apisixAdmin = apisixAdmin;
		this.cipher = cipher;
	}

	/**
	 * 计算当前有效的已授权路由码（按 routeKey 排序）。
	 */
	public List<String> effectiveRouteKeys(ApiKeyBind bind) {
		if (!bind.activeForAccess()) {
			return List.of();
		}
		Long tenantId = bind.getTenantId() != null ? bind.getTenantId() : TenantContextHolder.tenantId();
		Tenant tenant = this.tenantGateway.findById(tenantId).orElse(null);
		if (tenant == null || !tenant.active() || tenant.expired(OffsetDateTime.now())) {
			return List.of();
		}
		User user = this.userGateway.findById(bind.getUserId()).orElse(null);
		if (user == null || !user.active()) {
			return List.of();
		}
		Set<Long> authorized = new LinkedHashSet<>(this.bindGateway.findAuthorizedRouteIds(bind.getId()));
		if (authorized.isEmpty()) {
			return List.of();
		}
		return this.routeGateway.listActive().stream()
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
		return Map.copyOf(labels);
	}

	/** 领取在单独的短事务中完成。每次远程写入和最终确认都重新核对所有者。 */
	public ApiKeyBind deliver(ApiKeySyncLease lease) {
		ApiKeyBind bind = deliverOnce(lease);
		if (lease.action() == Action.DELETE) {
			return bind.withSyncState("SYNCED", null, OffsetDateTime.now());
		}
		ApiKeyBind current = requireBind(lease.id());
		if ("PENDING".equals(current.getSyncStatus())) {
			// 用户、租户或路由可能在投递期间被撤权。立即补一次，竞争或再次变化由定时对账承接。
			this.bindGateway.claim(lease.id(), null).ifPresent(this::deliverOnce);
			return requireBind(lease.id());
		}
		return current;
	}

	public void resyncByUser(long userId) {
		if (userId <= 0) {
			throw ServiceException.paramInvalid("联动用户无效");
		}
		resync(userId, 0L);
	}

	public void resyncByTenant(long tenantId) {
		if (tenantId <= 0) {
			throw ServiceException.paramInvalid("联动租户无效");
		}
		resync(0L, tenantId);
	}

	public void resyncAll() {
		resync(0L, 0L);
	}

	public void safeDeliver(ApiKeySyncLease lease) {
		try {
			deliver(lease);
		}
		catch (RuntimeException failure) {
			log.warn("API_KEY_SYNC_FAILED bindId={} errorType={}",
				lease.id(), failure.getClass().getSimpleName());
		}
	}

	private ApiKeyBind deliverOnce(ApiKeySyncLease lease) {
		try {
			ApiKeyBind bind = requireBind(lease.id());
			apply(lease, bind);
			this.bindGateway.settle(lease, true);
			return bind;
		}
		catch (RuntimeException failure) {
			try {
				this.bindGateway.settle(lease, false);
			}
			catch (RuntimeException lost) {
				failure.addSuppressed(lost);
			}
			throw failure;
		}
	}

	private void apply(ApiKeySyncLease lease, ApiKeyBind bind) {
		String appKey = bind.getAppKey();
		if (lease.action() == Action.DELETE) {
			requireOwner(lease);
			this.apisixAdmin.deleteCredential(appKey);
			requireOwner(lease);
			this.apisixAdmin.deleteConsumer(appKey);
			return;
		}
		if (lease.action() == Action.CREDENTIAL) {
			// 覆盖旧凭证前先清空路由授权。失败时只保留加密副本与待办，重放同一目标值。
			requireOwner(lease);
			this.apisixAdmin.upsertConsumer(appKey, buildLabels(bind, List.of()));
			String plaintext = this.cipher.decrypt(bind.getSecretKey());
			requireOwner(lease);
			this.apisixAdmin.upsertCredential(appKey, plaintext);
		}
		List<String> routes = effectiveRouteKeys(bind);
		if (lease.action() != Action.CREDENTIAL || !routes.isEmpty()) {
			requireOwner(lease);
			this.apisixAdmin.upsertConsumer(appKey, buildLabels(bind, routes));
		}
	}

	private void requireOwner(ApiKeySyncLease lease) {
		if (!this.bindGateway.owns(lease)) {
			throw new ServiceException(ErrorCode.CONFLICT, "API-Key 同步租约已失效");
		}
	}

	private ApiKeyBind requireBind(long id) {
		return this.bindGateway.findById(id)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "API-Key 不存在或不属于当前租户"));
	}

	private void resync(long userId, long tenantId) {
		long afterId = 0;
		List<ApiKeyBindRef> refs;
		do {
			refs = this.bindGateway.references(userId, tenantId, afterId);
			for (ApiKeyBindRef ref : refs) {
				LxTenant tenant = LxTenant.of(ref.tenantId(), ref.tenantCode(), IsolationMode.ROW, 0L);
				TenantContextHolder.runWith(tenant, () -> {
					this.bindGateway.invalidate(ref.id());
					this.bindGateway.claim(ref.id(), null).ifPresent(this::safeDeliver);
				});
				afterId = ref.id();
			}
		}
		while (!refs.isEmpty());
	}

	public List<String> authorizedRouteKeys(ApiKeyBind bind) {
		return new ArrayList<>(effectiveRouteKeys(bind));
	}
}
