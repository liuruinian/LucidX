package com.lucidx.system.app.service;

import com.lucidx.system.app.event.TenantAccessChangedEvent;
import com.lucidx.system.app.event.UserAccessChangedEvent;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 用户/租户状态变化的事务提交后联动：刷新受影响 API-Key 的消费者标签。
 */
@Component
public class ApiKeyAccessEventListener {

	private final ApiKeySyncService syncService;

	public ApiKeyAccessEventListener(ApiKeySyncService syncService) {
		this.syncService = syncService;
	}

	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onUserAccessChanged(UserAccessChangedEvent event) {
		this.syncService.resyncByUser(event.userId());
	}

	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onTenantAccessChanged(TenantAccessChangedEvent event) {
		this.syncService.resyncByTenant(event.tenantId());
	}
}
