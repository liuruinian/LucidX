package com.lucidx.ai.infrastructure.milvus;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.lucidx.ai.domain.gateway.VectorStoreGateway;
import com.lucidx.ai.domain.knowledge.VectorSearchResult;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.IndexParam;
import io.milvus.v2.service.vector.request.InsertReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.request.data.FloatVec;
import io.milvus.v2.service.vector.response.SearchResp;

/** Milvus 2.x vector adapter. Tenant filtering is always part of the server-side expression. */
public class MilvusVectorStoreGateway implements VectorStoreGateway {
	private final MilvusClientV2 client;

	public MilvusVectorStoreGateway(MilvusClientV2 client) {
		this.client = client;
	}

	@Override
	public void insert(String collection, long tenantId, String documentId, int chunkIndex, String text,
		float[] vector) {
		validate(collection, vector);
		JsonArray values = new JsonArray();
		for (float value : vector) {
			values.add(value);
		}
		JsonObject row = new JsonObject();
		row.addProperty("id", documentId + "_" + chunkIndex);
		row.addProperty("tenant_id", tenantId);
		row.addProperty("document_id", documentId);
		row.addProperty("chunk_index", chunkIndex);
		row.addProperty("text", text);
		row.add("vector", values);
		this.client.insert(InsertReq.builder().collectionName(collection).data(List.of(row)).build());
	}

	@Override
	public List<VectorSearchResult> search(String collection, long tenantId, float[] vector, int topK) {
		validate(collection, vector);
		if (topK < 1 || topK > 100) {
			throw new IllegalArgumentException("向量检索上限不合法");
		}
		SearchReq request = SearchReq.builder().collectionName(collection).annsField("vector")
			.metricType(IndexParam.MetricType.COSINE).topK(topK)
			.filter("tenant_id == " + tenantId)
			.outputFields(List.of("document_id", "chunk_index", "text"))
			.data(List.of(new FloatVec(vector))).build();
		SearchResp response = this.client.search(request);
		List<VectorSearchResult> results = new ArrayList<>();
		for (List<SearchResp.SearchResult> row : response.getSearchResults()) {
			for (SearchResp.SearchResult result : row) {
				Map<String, Object> entity = result.getEntity();
				results.add(new VectorSearchResult(String.valueOf(entity.get("document_id")),
					Integer.parseInt(String.valueOf(entity.get("chunk_index"))), result.getScore(),
					String.valueOf(entity.get("text"))));
			}
		}
		return List.copyOf(results);
	}

	private static void validate(String collection, float[] vector) {
		if (collection == null || collection.isBlank() || collection.length() > 255 || vector == null
				|| vector.length == 0 || vector.length > 32_768) {
			throw new IllegalArgumentException("Milvus 向量参数不合法");
		}
	}
}
