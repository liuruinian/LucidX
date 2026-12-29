package com.lucidx.ai.app.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentQueryService {
	List<AgentResult> list(Long tenantId);

	Optional<PublicAgentResult> findPublic(UUID publicUuid);
}
