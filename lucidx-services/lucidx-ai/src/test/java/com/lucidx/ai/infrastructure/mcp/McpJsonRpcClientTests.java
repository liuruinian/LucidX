package com.lucidx.ai.infrastructure.mcp;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class McpJsonRpcClientTests {
	@Test
	void constructorWhenTimeoutExceedsLimitRejectsIt() {
		assertThatThrownBy(() -> new McpJsonRpcClient(JsonMapper.builder().build(), Duration.ofMinutes(3)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void callWhenEndpointUsesHttpRejectsItBeforeNetwork() {
		McpJsonRpcClient client = new McpJsonRpcClient(JsonMapper.builder().build(), Duration.ofSeconds(2));
		assertThatThrownBy(() -> client.call(java.net.URI.create("http://example.com/mcp"), "tools/list", Map.of()))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void callToolWhenNameIsBlankRejectsItBeforeNetwork() {
		McpJsonRpcClient client = new McpJsonRpcClient(JsonMapper.builder().build(), Duration.ofSeconds(2));
		assertThatThrownBy(() -> client.callTool(java.net.URI.create("https://example.com/mcp"), "", Map.of()))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
