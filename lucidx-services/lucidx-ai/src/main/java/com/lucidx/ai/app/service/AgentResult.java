package com.lucidx.ai.app.service;

import java.util.UUID;

/** Application projection for an Agent draft or published snapshot. */
public record AgentResult(UUID id, Long tenantId, String name, String slug, int draftRevision,
		Integer publishedRevision, UUID publicUuid, boolean memoryEnabled, boolean enabled) { }
