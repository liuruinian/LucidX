package com.lucidx.system.app.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.lucidx.common.audit.AuditActor;
import com.lucidx.common.audit.AuditActorProvider;
import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditEventSink;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.ApiKeySecretRevisionGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.value.ApiKeySecretRevision;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 密文更新、修订历史和审计必须在同一个短事务内完成。 */
@Service
public class ApiKeySecretMaintenanceTransactionService {

	private final ApiKeyBindGateway bindings;

	private final ApiKeySecretRevisionGateway revisions;

	private final AuditEventSink auditSink;

	private final AuditActorProvider actors;

	private final Clock clock;

	public ApiKeySecretMaintenanceTransactionService(ApiKeyBindGateway bindings,
			ApiKeySecretRevisionGateway revisions, AuditEventSink auditSink, AuditActorProvider actors,
			ObjectProvider<Clock> clocks) {
		this.bindings = bindings;
		this.revisions = revisions;
		this.auditSink = auditSink;
		this.actors = actors;
		this.clock = clocks.getIfAvailable(Clock::systemUTC);
	}

	@Transactional
	public boolean reencrypt(long bindId, long expectedVersion, String expectedCipher, String newCipher) {
		ApiKeyBind bind = requireBind(bindId);
		if (!this.bindings.updateSecretCipher(bindId, expectedVersion, expectedCipher, newCipher)) {
			return false;
		}
		this.revisions.insert(bindId, bind.getTenantId(), expectedCipher, newCipher, currentOperator());
		appendAudit(bindId, "system:apikey:secret:reencrypt", "MASTER_KEY_ROTATION");
		return true;
	}

	@Transactional
	public boolean downgrade(long bindId, long expectedVersion, String expectedCipher, String newCipher) {
		ApiKeyBind bind = requireBind(bindId);
		if (!this.bindings.updateSecretCipher(bindId, expectedVersion, expectedCipher, newCipher)) {
			return false;
		}
		this.revisions.markActiveRolledBack(bindId, currentOperator());
		this.revisions.insert(bindId, bind.getTenantId(), expectedCipher, newCipher, currentOperator());
		appendAudit(bindId, "system:apikey:secret:downgrade", "MASTER_KEY_DOWNGRADE");
		return true;
	}

	@Transactional
	public boolean rollback(ApiKeySecretRevision revision, long expectedVersion) {
		ApiKeyBind bind = requireBind(revision.bindId());
		if (!bind.getSecretKey().equals(revision.newCipher())
				|| !this.bindings.updateSecretCipher(revision.bindId(), expectedVersion, revision.newCipher(),
					revision.oldCipher())) {
			return false;
		}
		if (!this.revisions.markRolledBack(revision.id(), revision.bindId(), currentOperator())) {
			throw new ServiceException(ErrorCode.CONFLICT, "API-Key 密文修订已被其他任务回退");
		}
		appendAudit(revision.bindId(), "system:apikey:secret:rollback", "MASTER_KEY_ROLLBACK");
		return true;
	}

	private ApiKeyBind requireBind(long bindId) {
		return this.bindings.findById(bindId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "API-Key 不存在或不属于当前租户"));
	}

	private void appendAudit(long bindId, String operation, String reasonCode) {
		AuditActor actor = this.actors.currentActor();
		AuditEvent event = new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.SYSTEM, actor.tenantId(),
			actor.kind(), actor.actorId(), actor.actingBy(), operation, "APIKEY", Long.toString(bindId),
			AuditEvent.Outcome.SUCCESS, Instant.now(this.clock), AuditEvent.trace(actor.traceId()),
			Map.of("reasonCode", reasonCode));
		this.auditSink.append(event);
	}

	private String currentOperator() {
		String actor = this.actors.currentActor().actorId();
		if (actor == null || actor.isBlank()) {
			return "system";
		}
		return actor.length() <= 64 ? actor : actor.substring(0, 64);
	}
}
