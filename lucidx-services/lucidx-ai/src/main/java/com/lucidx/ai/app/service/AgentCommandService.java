package com.lucidx.ai.app.service;

import java.util.UUID;

public interface AgentCommandService {
	AgentResult create(Long tenantId, String name, String slug, String systemPrompt, boolean memoryEnabled);

	AgentResult publish(Long tenantId, UUID agentId);
}
