package com.lucidx.ai.infrastructure.milvus;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MilvusVectorStoreGatewayTests {
	@Test
	void vectorValidationWhenVectorIsEmptyRejectsIt() {
		assertThatThrownBy(() -> new MilvusVectorStoreGateway(null)
			.insert("tenant_collection", 1, "doc", 0, "text", new float[0]))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
