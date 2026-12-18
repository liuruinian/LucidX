package com.lucidx.bff.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class BffAuditLogger {

    private static final Logger log = LoggerFactory.getLogger("LUCIDX_AUTH_AUDIT");
    private final BffRequestService requestService;
    private final com.lucidx.common.audit.redis.ReactiveAuditQueue queue;

    public BffAuditLogger(BffRequestService requestService, com.lucidx.common.audit.redis.ReactiveAuditQueue queue) {
        this.requestService = requestService;
        this.queue = queue;
    }

    public reactor.core.publisher.Mono<Void> persist(String event, Long tenantId, String tenantCode, String username,
                                                     String userId, String ip, String userAgent, String result, String traceId) {
        var metadata = new java.util.LinkedHashMap<String, String>();
        metadata.put("subjectHash", com.lucidx.common.audit.AuditJson.hash((tenantCode == null ? "" : tenantCode) + "|" + (username == null ? "" : username)));
        metadata.put("tenantCodeHash", com.lucidx.common.audit.AuditJson.hash(tenantCode));
        metadata.put("ipHash", com.lucidx.common.audit.AuditJson.hash(ip));
        metadata.put("uaHash", com.lucidx.common.audit.AuditJson.hash(userAgent));
        metadata.put("reasonCode", result);
        boolean user = com.lucidx.common.audit.AuditEvent.positiveId(userId);
        var audit = new com.lucidx.common.audit.AuditEvent(java.util.UUID.randomUUID().toString(), com.lucidx.common.audit.AuditEvent.Source.BFF,
            tenantId, user ? com.lucidx.common.audit.AuditEvent.Kind.USER : com.lucidx.common.audit.AuditEvent.Kind.UNKNOWN,
            user ? userId : null, null, "bff:" + event.toLowerCase(java.util.Locale.ROOT), "USER", user ? userId : null,
            "SUCCESS".equals(result) ? com.lucidx.common.audit.AuditEvent.Outcome.SUCCESS : com.lucidx.common.audit.AuditEvent.Outcome.FAILURE,
            java.time.Instant.now(), com.lucidx.common.audit.AuditEvent.trace(traceId), metadata);
        return queue.append(audit).doOnError(error -> log.error("BFF_AUDIT_SOURCE_FAILED event={} errorType={}", event, error.getClass().getSimpleName()));
    }

    public void record(String event, String tenantCode, String username, String userId,
                       String ip, String userAgent, String result, String traceId) {
        log.info("AUTH_EVENT event={} tenant={} user={} userId={} ipHash={} uaHash={} result={} traceId={}",
            event,
            tenantCode == null || tenantCode.isBlank() ? "-" : tenantCode,
            requestService.maskUsername(username),
            userId == null ? "-" : userId,
            BffTokens.sha256(ip),
            BffTokens.sha256(userAgent),
            result,
            traceId == null ? "-" : traceId);
    }
}
