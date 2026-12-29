package com.lucidx.ai.infrastructure.mcp;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Map;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class McpJsonRpcClientLiveIntegrationTest {
	@Test
	void toolsListAndToolsCallWhenLocalMcpServerIsRunningUseJsonRpcOverHttp() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/mcp", exchange -> {
			String request = new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			String response = request.contains("tools/list")
				? "{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"result\":{\"tools\":[{\"name\":\"echo\"}]}}"
				: "{\"jsonrpc\":\"2.0\",\"id\":\"1\",\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}}";
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(200, response.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
			try (var output = exchange.getResponseBody()) {
				output.write(response.getBytes(java.nio.charset.StandardCharsets.UTF_8));
			}
		});
		server.start();
		try {
			McpJsonRpcClient client = new McpJsonRpcClient(JsonMapper.builder().build(), Duration.ofSeconds(5), true);
			String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/mcp";
			assertThat(client.listTools(java.net.URI.create(endpoint))).contains("echo");
			assertThat(client.callTool(java.net.URI.create(endpoint), "echo", Map.of("value", "ok")))
				.contains("ok");
		}
		finally {
			server.stop(0);
		}
	}
}
