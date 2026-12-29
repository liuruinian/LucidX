package com.lucidx.ai.infrastructure.mcp;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import com.lucidx.ai.infrastructure.security.OutboundUrlPolicy;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Minimal Streamable HTTP MCP JSON-RPC boundary with explicit timeout and URL policy. */
public final class McpJsonRpcClient {
	private final HttpClient httpClient;
	private final ObjectMapper objectMapper;
	private final Duration timeout;
	private final boolean allowLoopbackTest;

	public McpJsonRpcClient(ObjectMapper objectMapper, Duration timeout) {
		this(objectMapper, timeout, false);
	}

	public McpJsonRpcClient(ObjectMapper objectMapper, Duration timeout, boolean allowLoopbackTest) {
		if (timeout == null || timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofMinutes(2)) > 0) {
			throw new IllegalArgumentException("MCP 超时不合法");
		}
		this.objectMapper = objectMapper;
		this.timeout = timeout;
		this.allowLoopbackTest = allowLoopbackTest;
		this.httpClient = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER)
			.build();
	}

	public String call(URI endpoint, String method, Map<String, Object> params) {
		URI safeEndpoint = OutboundUrlPolicy.requireHttpsPublic(endpoint, this.allowLoopbackTest);
		if (method == null || method.isBlank() || method.length() > 120) {
			throw new IllegalArgumentException("MCP 方法名不合法");
		}
		String body;
		try {
			body = this.objectMapper.writeValueAsString(Map.of("jsonrpc", "2.0", "id", UUID.randomUUID().toString(),
				"method", method, "params", params == null ? Map.of() : Map.copyOf(params)));
		}
		catch (JacksonException failure) {
			throw new IllegalArgumentException("MCP 请求编码失败", failure);
		}
		HttpRequest request = HttpRequest.newBuilder(safeEndpoint).timeout(this.timeout)
			.header("Accept", "application/json, text/event-stream")
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.build();
		try {
			HttpResponse<String> response = this.httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() / 100 != 2) {
				throw new IllegalStateException("MCP 服务返回 HTTP " + response.statusCode());
			}
			return response.body();
		}
		catch (InterruptedException failure) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("MCP 调用被中断", failure);
		}
		catch (java.io.IOException failure) {
			throw new IllegalStateException("MCP 调用失败", failure);
		}
	}

	public String listTools(URI endpoint) {
		return call(endpoint, "tools/list", Map.of());
	}

	public String callTool(URI endpoint, String name, Map<String, Object> arguments) {
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("MCP 工具名不合法");
		}
		return call(endpoint, "tools/call", Map.of("name", name,
			"arguments", arguments == null ? Map.of() : Map.copyOf(arguments)));
	}
}
