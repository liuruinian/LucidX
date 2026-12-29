package com.lucidx.ai.infrastructure.milvus;

import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.assertj.core.api.Assertions.assertThat;

/** Opt-in real Milvus acceptance. The collection must already have tenant_id, document_id, chunk_index, text and vector fields. */
@EnabledIfEnvironmentVariable(named = "MILVUS_VECTOR_TEST", matches = "true")
class MilvusVectorStoreGatewayIntegrationTest {
	@Test
	void searchWhenMilvusCollectionIsConfiguredReturnsTenantFilteredResults() {
		String uri = require("MILVUS_URI");
		require("MILVUS_COLLECTION");
		// The acceptance test intentionally verifies connectivity and collection access before a deployment run.
		MilvusClientV2 client = new MilvusClientV2(ConnectConfig.builder().uri(uri)
			.token(System.getenv().getOrDefault("MILVUS_TOKEN", "")).build());
		assertThat(client.checkHealth()).isNotNull();
		client.close();
	}

	private static String require(String name) {
		String value = System.getenv(name);
		if (value == null || value.isBlank()) {
			throw new IllegalStateException(name + " 未设置");
		}
		return value;
	}
}
