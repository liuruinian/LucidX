package com.lucidx.system.app.service;

import java.util.List;

import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.support.ApiKeySecretCipher;
import com.lucidx.system.app.vo.ApiKeySecretMaintenanceVO;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.ApiKeySecretRevisionGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.value.ApiKeyBindRef;
import com.lucidx.system.domain.model.value.ApiKeySecretRevision;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;

/** 主密钥维护按租户分批执行；任何 APISIX 租约字段都不由本服务修改。 */
@Service
public class ApiKeySecretMaintenanceService {

	private static final Logger log = LoggerFactory.getLogger(ApiKeySecretMaintenanceService.class);

	private static final int MAX_BATCH_SIZE = 500;

	private final ApiKeyBindGateway bindings;

	private final ApiKeySecretRevisionGateway revisions;

	private final ApiKeySecretMaintenanceTransactionService transactions;

	private final ApiKeySecretCipher cipher;

	public ApiKeySecretMaintenanceService(ApiKeyBindGateway bindings,
			ApiKeySecretRevisionGateway revisions, ApiKeySecretMaintenanceTransactionService transactions,
			ApiKeySecretCipher cipher) {
		this.bindings = bindings;
		this.revisions = revisions;
		this.transactions = transactions;
		this.cipher = cipher;
	}

	public ApiKeySecretMaintenanceVO reencryptBatch(int limit) {
		return reencryptBatch(limit, 0);
	}

	public ApiKeySecretMaintenanceVO reencryptBatch(int limit, long afterId) {
		requireLimit(limit);
		requireCursor(afterId);
		Counters counters = new Counters(afterId);
		while (counters.scanned < limit) {
			List<ApiKeyBindRef> refs = this.bindings.references(0, tenantFilter(), counters.afterId);
			if (refs.isEmpty()) {
				break;
			}
			for (ApiKeyBindRef ref : refs) {
				if (counters.scanned >= limit) {
					break;
				}
				counters.scanned++;
				counters.afterId = ref.id();
				LxTenant tenant = LxTenant.of(ref.tenantId(), ref.tenantCode(), IsolationMode.ROW, 0L);
				TenantContextHolder.runWith(tenant, () -> reencryptOne(ref, counters));
			}
		}
		return counters.result();
	}

	public ApiKeySecretMaintenanceVO verifyBatch(int limit) {
		return verifyBatch(limit, 0);
	}

	public ApiKeySecretMaintenanceVO verifyBatch(int limit, long afterId) {
		requireLimit(limit);
		requireCursor(afterId);
		Counters counters = new Counters(afterId);
		while (counters.scanned < limit) {
			List<ApiKeyBindRef> refs = this.bindings.references(0, tenantFilter(), counters.afterId);
			if (refs.isEmpty()) {
				break;
			}
			for (ApiKeyBindRef ref : refs) {
				if (counters.scanned >= limit) {
					break;
				}
				counters.scanned++;
				counters.afterId = ref.id();
				LxTenant tenant = LxTenant.of(ref.tenantId(), ref.tenantCode(), IsolationMode.ROW, 0L);
				TenantContextHolder.runWith(tenant, () -> verifyOne(ref, counters));
			}
		}
		return counters.result();
	}

	public ApiKeySecretMaintenanceVO rollbackBatch(int limit) {
		return rollbackBatch(limit, 0);
	}

	public ApiKeySecretMaintenanceVO rollbackBatch(int limit, long afterId) {
		requireLimit(limit);
		requireCursor(afterId);
		Counters counters = new Counters(afterId);
		while (counters.scanned < limit) {
			List<ApiKeyBindRef> refs = this.revisions.activeReferences(tenantFilter(), counters.afterId);
			if (refs.isEmpty()) {
				break;
			}
			for (ApiKeyBindRef ref : refs) {
				if (counters.scanned >= limit) {
					break;
				}
				counters.scanned++;
				counters.afterId = ref.id();
				LxTenant tenant = LxTenant.of(ref.tenantId(), ref.tenantCode(), IsolationMode.ROW, 0L);
				TenantContextHolder.runWith(tenant, () -> rollbackOne(ref, counters));
			}
		}
		return counters.result();
	}

	public ApiKeySecretMaintenanceVO downgradeBatch(int limit) {
		return downgradeBatch(limit, 0);
	}

	public ApiKeySecretMaintenanceVO downgradeBatch(int limit, long afterId) {
		requireLimit(limit);
		requireCursor(afterId);
		Counters counters = new Counters(afterId);
		while (counters.scanned < limit) {
			List<ApiKeyBindRef> refs = this.bindings.references(0, tenantFilter(), counters.afterId);
			if (refs.isEmpty()) {
				break;
			}
			for (ApiKeyBindRef ref : refs) {
				if (counters.scanned >= limit) {
					break;
				}
				counters.scanned++;
				counters.afterId = ref.id();
				LxTenant tenant = LxTenant.of(ref.tenantId(), ref.tenantCode(), IsolationMode.ROW, 0L);
				TenantContextHolder.runWith(tenant, () -> downgradeOne(ref, counters));
			}
		}
		return counters.result();
	}

	private void reencryptOne(ApiKeyBindRef ref, Counters counters) {
		ApiKeyBind bind = this.bindings.findById(ref.id()).orElse(null);
		if (bind == null || !this.cipher.requiresReencryption(bind.getSecretKey())) {
			return;
		}
		try {
			String upgraded = this.cipher.reencrypt(bind.getSecretKey());
			if (this.transactions.reencrypt(bind.getId(), bind.getVersion(), bind.getSecretKey(), upgraded)) {
				counters.updated++;
			}
			else {
				counters.deferred++;
			}
		}
		catch (RuntimeException failure) {
			counters.failed++;
			log.warn("API_KEY_REENCRYPT_FAILED bindId={} errorType={}", bind.getId(),
				failure.getClass().getSimpleName());
		}
	}

	private void verifyOne(ApiKeyBindRef ref, Counters counters) {
		ApiKeyBind bind = this.bindings.findById(ref.id()).orElse(null);
		if (bind != null && this.cipher.verify(bind.getSecretKey())) {
			counters.verified++;
		}
		else {
			counters.invalid++;
		}
	}

	private void rollbackOne(ApiKeyBindRef ref, Counters counters) {
		try {
			ApiKeySecretRevision revision = this.revisions.latestActive(ref.id()).orElse(null);
			ApiKeyBind bind = this.bindings.findById(ref.id()).orElse(null);
			if (revision == null || bind == null || !this.cipher.verify(revision.oldCipher())) {
				counters.failed++;
				return;
			}
			if (this.transactions.rollback(revision, bind.getVersion())) {
				counters.rolledBack++;
			}
			else {
				counters.deferred++;
			}
		}
		catch (RuntimeException failure) {
			counters.failed++;
			log.warn("API_KEY_ROLLBACK_FAILED bindId={} errorType={}", ref.id(),
				failure.getClass().getSimpleName());
		}
	}

	private void downgradeOne(ApiKeyBindRef ref, Counters counters) {
		ApiKeyBind bind = this.bindings.findById(ref.id()).orElse(null);
		if (bind == null || !this.cipher.requiresDowngrade(bind.getSecretKey())) {
			return;
		}
		try {
			String downgraded = this.cipher.downgrade(bind.getSecretKey());
			if (this.transactions.downgrade(bind.getId(), bind.getVersion(), bind.getSecretKey(), downgraded)) {
				counters.updated++;
			}
			else {
				counters.deferred++;
			}
		}
		catch (RuntimeException failure) {
			counters.failed++;
			log.warn("API_KEY_DOWNGRADE_FAILED bindId={} errorType={}", bind.getId(),
				failure.getClass().getSimpleName());
		}
	}

	private long tenantFilter() {
		LxTenant tenant = TenantContextHolder.require();
		return tenant.platformWide() ? 0 : tenant.tenantId();
	}

	private static void requireLimit(int limit) {
		if (limit < 1 || limit > MAX_BATCH_SIZE) {
			throw new IllegalArgumentException("批量大小必须为 1 至 500");
		}
	}

	private static void requireCursor(long afterId) {
		if (afterId < 0) {
			throw new IllegalArgumentException("游标不能为负数");
		}
	}

	private static final class Counters {

		private Counters(long afterId) {
			this.afterId = afterId;
		}

		private long scanned;

		private long afterId;

		private long updated;

		private long deferred;

		private long failed;

		private long verified;

		private long invalid;

		private long rolledBack;

		private ApiKeySecretMaintenanceVO result() {
			return new ApiKeySecretMaintenanceVO(this.scanned, this.updated, this.deferred, this.failed,
				this.verified, this.invalid, this.rolledBack, this.afterId);
		}
	}
}
