package com.lucidx.ai.app.service;

import java.util.UUID;

public interface KnowledgeCommandService {
	KnowledgeBaseResult createBase(Long tenantId, String name);

	UUID ingestText(Long tenantId, UUID baseId, String fileName, String contentType, String content);
}
