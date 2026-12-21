package com.lucidx.system.app.service;

import java.util.Optional;

import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.config.ApiKeyProperties;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.model.value.ApiKeyBindRef;
import com.lucidx.system.domain.model.value.ApiKeySyncLease;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 仅后台对账按时间领取。用户更改授权后的即时同步不受这个间隔影响。 */
@Component
public class ApiKeyReconciler {
	private static final Logger log = LoggerFactory.getLogger(ApiKeyReconciler.class);

	private final ApiKeyBindGateway bindings;

	private final ApiKeySyncService sync;

	private final TransactionTemplate transaction;

	private final boolean enabled;

	private final long intervalMillis;

	private final int batchSize;

	public ApiKeyReconciler(
		ApiKeyBindGateway bindings,
		ApiKeySyncService sync,
		PlatformTransactionManager transactions,
		ApiKeyProperties settings
	) {
		this.bindings = bindings;
		this.sync = sync;
		this.transaction = new TransactionTemplate(transactions);
		this.enabled = settings.isReconcileEnabled() && !settings.getApisixAdminKey().isBlank();
		this.intervalMillis = settings.getReconcileIntervalMs();
		this.batchSize = settings.getReconcileBatchSize();
		if (this.batchSize < 1 || this.batchSize > 1000 || this.intervalMillis < 1) {
			throw new IllegalArgumentException("API-Key 对账周期或批次无效");
		}
	}

	@Scheduled(
		fixedDelayString = "${lucidx.apikey.reconcile-interval-ms:60000}",
		initialDelayString = "${lucidx.apikey.reconcile-initial-delay-ms:30000}"
	)
	public void scheduled() {
		if (!this.enabled) {
			return;
		}

		try {
			runBatch();
		}
		catch (RuntimeException failure) {
			log.error("API_KEY_RECONCILE_FAILED errorType={}", failure.getClass().getSimpleName());
		}
	}

	public int runBatch() {
		int processed = 0;
		while (processed < this.batchSize) {
			Optional<Claimed> next = this.transaction.execute(status -> claimNext());
			if (next == null || next.isEmpty()) {
				break;
			}
			Claimed claimed = next.orElseThrow();
			TenantContextHolder.runWith(claimed.tenant(), () -> this.sync.safeDeliver(claimed.lease()));
			processed++;
		}
		return processed;
	}

	private Optional<Claimed> claimNext() {
		Optional<ApiKeyBindRef> locked = this.bindings.lockDue(this.intervalMillis);
		if (locked.isEmpty()) {
			return Optional.empty();
		}
		ApiKeyBindRef ref = locked.orElseThrow();
		LxTenant tenant = LxTenant.of(ref.tenantId(), ref.tenantCode(), IsolationMode.ROW, 0L);
		return TenantContextHolder.callWith(tenant, () -> this.bindings.claim(ref.id(), null))
			.map(lease -> new Claimed(tenant, lease));
	}

	private record Claimed(LxTenant tenant, ApiKeySyncLease lease) {
	}

}
