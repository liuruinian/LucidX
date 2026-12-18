package com.lucidx.system.domain.model.entity;

import com.lucidx.common.audit.AuditEvent;

import java.time.Instant;

public record AuditRecord(AuditEvent event, Instant receivedAt) {
}
