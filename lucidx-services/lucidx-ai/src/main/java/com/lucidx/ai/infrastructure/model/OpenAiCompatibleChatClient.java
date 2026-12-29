package com.lucidx.ai.infrastructure.model;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.lucidx.ai.domain.model.ChatCompletionResult;
import com.lucidx.ai.domain.model.ChatMessage;
import com.lucidx.ai.infrastructure.security.OutboundUrlPolicy;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Call an OpenAI-compatible chat completion endpoint with bounded resources. */
public final class OpenAiCompatibleChatClient {
	private final ObjectMapper objectMapper;
	private final HttpClient httpClient;
	private final Duration timeout;

	public OpenAiCompatibleChatClient(ObjectMapper objectMapper, Duration timeout) {
		if (timeout == null || timeout.isZero() || timeout.isNegative() || timeout.compareTo(Duration.ofMinutes(2)) > 0) {
			throw new IllegalArgumentException("模型调用超时不合法");
		}
		this.objectMapper = objectMapper;
		this.timeout = timeout;
		this.httpClient = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER)
			.build();
	}

	public ChatCompletionResult complete(URI endpoint, String apiKey, String model, List<ChatMessage> messages) {
		URI safeEndpoint = OutboundUrlPolicy.requireHttpsPublic(endpoint);
		if (apiKey == null || apiKey.isBlank() || model == null || model.isBlank() || messages == null
				|| messages.isEmpty() || messages.size() > 100) {
			throw new IllegalArgumentException("模型调用参数不合法");
		}
		String body;
		try {
			body = this.objectMapper.writeValueAsString(Map.of("model", model, "messages", messages,
				"stream", false));
		}
		catch (JacksonException failure) {
			throw new IllegalArgumentException("模型请求编码失败", failure);
		}
		HttpRequest request = HttpRequest.newBuilder(safeEndpoint).timeout(this.timeout)
			.header("Authorization", "Bearer " + apiKey)
			.header("Content-Type", "application/json")
			.header("Accept", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.build();
		try {
			HttpResponse<String> response = this.httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() / 100 != 2) {
				throw new IllegalStateException("模型供应商返回 HTTP " + response.statusCode());
			}
			JsonNode root = this.objectMapper.readTree(response.body());
			JsonNode choices = root.path("choices");
			if (!choices.isArray() || choices.isEmpty()) {
				throw new IllegalStateException("模型响应缺少 choices");
			}
			String content = choices.get(0).path("message").path("content").asText(null);
			if (content == null) {
				throw new IllegalStateException("模型响应缺少正文");
			}
			JsonNode usage = root.path("usage");
			return new ChatCompletionResult(content, nullableLong(usage.path("prompt_tokens")),
				nullableLong(usage.path("completion_tokens")));
		}
		catch (InterruptedException failure) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("模型调用被中断", failure);
		}
		catch (java.io.IOException failure) {
			throw new IllegalStateException("模型调用失败", failure);
		}
	}

	private static Long nullableLong(JsonNode node) {
		return node.isNumber() ? node.longValue() : null;
	}
}
