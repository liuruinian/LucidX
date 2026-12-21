package com.lucidx.system.domain.model.entity;

import java.time.Instant;

import com.lucidx.common.audit.AuditEvent;

public record AuditRecord(AuditEvent event, Instant receivedAt) {
}
