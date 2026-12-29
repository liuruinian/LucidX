package com.lucidx.ai.app.service;

import java.util.List;
import java.util.UUID;

public interface KnowledgeQueryService {
	List<KnowledgeBaseResult> listBases(Long tenantId);

	List<KnowledgeSearchResult> search(Long tenantId, UUID baseId, String query, int limit);
}
