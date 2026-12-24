package com.lucidx.system.domain.model.entity;

import java.time.Instant;
import java.util.UUID;

/** 审计哈希链中的一条归档证据。 */
public record AuditArchiveEntry(String chainId, long sequence, UUID eventId, Long tenantId,
		String previousHash, String entryHash, String eventJson, Instant archivedAt) {
}
