package com.lucidx.ai.infrastructure.milvus;

import java.util.List;

import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.DataType;
import io.milvus.v2.service.collection.request.CreateCollectionReq;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "MILVUS_LIVE_TEST", matches = "true")
class MilvusVectorStoreGatewayLiveTest {
	@Test
	void insertAndSearchWhenStandaloneMilvusIsAvailableFiltersTenant() {
		String uri = System.getenv().getOrDefault("MILVUS_URI", "http://127.0.0.1:19530");
		String collection = "lucidx_live_" + System.nanoTime();
		MilvusClientV2 client = new MilvusClientV2(ConnectConfig.builder().uri(uri).build());
		client.createCollection(CreateCollectionReq.builder().collectionName(collection)
			.collectionSchema(CreateCollectionReq.CollectionSchema.builder().fieldSchemaList(List.of(
				CreateCollectionReq.FieldSchema.builder().name("id").dataType(DataType.VarChar).maxLength(128)
					.isPrimaryKey(true).autoID(false).build(),
				CreateCollectionReq.FieldSchema.builder().name("tenant_id").dataType(DataType.Int64).build(),
				CreateCollectionReq.FieldSchema.builder().name("document_id").dataType(DataType.VarChar).maxLength(128).build(),
				CreateCollectionReq.FieldSchema.builder().name("chunk_index").dataType(DataType.Int32).build(),
				CreateCollectionReq.FieldSchema.builder().name("text").dataType(DataType.VarChar).maxLength(2048).build(),
				CreateCollectionReq.FieldSchema.builder().name("vector").dataType(DataType.FloatVector).dimension(3).build()
			)).build()).build());
		MilvusVectorStoreGateway gateway = new MilvusVectorStoreGateway(client);
		gateway.insert(collection, 1, "doc-a", 0, "tenant one", new float[]{1, 0, 0});
		gateway.insert(collection, 2, "doc-b", 0, "tenant two", new float[]{1, 0, 0});
		client.createIndex(io.milvus.v2.service.index.request.CreateIndexReq.builder().collectionName(collection)
			.indexParams(List.of(io.milvus.v2.common.IndexParam.builder().fieldName("vector")
				.indexType(io.milvus.v2.common.IndexParam.IndexType.FLAT)
				.metricType(io.milvus.v2.common.IndexParam.MetricType.COSINE).build())).build());
		client.flush(io.milvus.v2.service.utility.request.FlushReq.builder().collectionNames(List.of(collection)).build());
		client.loadCollection(io.milvus.v2.service.collection.request.LoadCollectionReq.builder()
			.collectionName(collection).build());

		assertThat(gateway.search(collection, 1, new float[]{1, 0, 0}, 5))
			.extracting(result -> result.documentId()).containsExactly("doc-a");
		client.dropCollection(io.milvus.v2.service.collection.request.DropCollectionReq.builder()
			.collectionName(collection).build());
		client.close();
	}
}
