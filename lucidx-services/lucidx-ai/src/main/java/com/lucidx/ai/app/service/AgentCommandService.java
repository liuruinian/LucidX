package com.lucidx.ai.app.service;

import java.util.UUID;

public interface AgentCommandService {
	AgentResult create(Long tenantId, String name, String slug, String systemPrompt, boolean memoryEnabled);
	AgentResult update(Long tenantId, UUID id, String name, String slug, String systemPrompt, boolean memoryEnabled);
	void delete(Long tenantId, UUID id);

	AgentResult publish(Long tenantId, UUID agentId);
}
