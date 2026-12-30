package com.lucidx.ai.app.service;

import java.util.UUID;

public interface KnowledgeCommandService {
	KnowledgeBaseResult createBase(Long tenantId, String name);
	KnowledgeBaseResult updateBase(Long tenantId, UUID id, String name);
	void deleteBase(Long tenantId, UUID id);

	UUID ingestText(Long tenantId, UUID baseId, String fileName, String contentType, String content);
}
