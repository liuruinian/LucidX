package com.lucidx.auth.audit;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.audit.redis.SyncAuditPublisher;
import com.lucidx.common.core.context.TraceContext;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthAuditService {
    private final SyncAuditPublisher publisher;

    public AuthAuditService(SyncAuditPublisher publisher) {
        this.publisher = publisher;
    }

    public void credential(Long tenantId, String userId, String tenantCode, String username, boolean success, String reason) {
        var metadata = new LinkedHashMap<String, String>();
        metadata.put("subjectHash", AuditJson.hash((tenantCode == null ? "" : tenantCode) + "|" + (username == null ? "" : username)));
        metadata.put("tenantCodeHash", AuditJson.hash(tenantCode));
        metadata.put("reasonCode", reason);
        emit(tenantId, success && AuditEvent.positiveId(userId) ? userId : null, "auth:credential", success, metadata);
    }

    public void emit(Long tenantId, String userId, String operation, boolean success, Map<String, String> metadata) {
        publisher.append(new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.AUTH, tenantId,
            AuditEvent.positiveId(userId) ? AuditEvent.Kind.USER : AuditEvent.Kind.UNKNOWN,
            AuditEvent.positiveId(userId) ? userId : null, null, operation, "USER", AuditEvent.positiveId(userId) ? userId : null,
            success ? AuditEvent.Outcome.SUCCESS : AuditEvent.Outcome.FAILURE, Instant.now(), AuditEvent.trace(TraceContext.get()), metadata));
    }
}
