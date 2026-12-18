package com.lucidx.system.app.vo;

import com.lucidx.common.audit.AuditEvent;

import java.time.Instant;
import java.util.Map;

public record AuditVO(String eventId, AuditEvent.Source source, Long tenantId, AuditEvent.Kind actorKind,
                      String actorId, String actingBy, String operation, String targetType, String targetId,
                      AuditEvent.Outcome outcome, Instant occurredAt, Instant receivedAt, String traceId,
                      Map<String, String> metadata) {
}
