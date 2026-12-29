package com.lucidx.ai.domain.gateway;

import java.util.List;

import com.lucidx.ai.domain.knowledge.VectorSearchResult;

public interface VectorStoreGateway {
	void insert(String collection, long tenantId, String documentId, int chunkIndex, String text, float[] vector);

	List<VectorSearchResult> search(String collection, long tenantId, float[] vector, int topK);
}
