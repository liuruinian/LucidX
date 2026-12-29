package com.lucidx.ai.app.service.impl;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.ModelChatService;
import com.lucidx.ai.app.service.ChatCompletionView;
import com.lucidx.ai.app.service.ChatMessageRequest;
import com.lucidx.ai.config.AiProperties;
import com.lucidx.ai.domain.security.SecretCipher;
import com.lucidx.ai.infrastructure.model.OpenAiCompatibleChatClient;
import com.lucidx.ai.domain.model.ChatCompletionResult;
import com.lucidx.ai.domain.model.ChatMessage;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class ModelChatServiceImpl implements ModelChatService {
	private final JdbcTemplate jdbcTemplate;
	private final String secretsMasterKey;
	private final OpenAiCompatibleChatClient client;

	public ModelChatServiceImpl(JdbcTemplate jdbcTemplate, AiProperties properties, ObjectMapper objectMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.secretsMasterKey = properties.getSecretsMasterKey();
		this.client = new OpenAiCompatibleChatClient(objectMapper, Duration.ofSeconds(60));
	}

	@Override
	@Transactional(readOnly = true)
	public ChatCompletionView complete(Long tenantId, UUID modelId, List<ChatMessageRequest> messages) {
		ProviderRow row = this.jdbcTemplate.queryForObject("""
			SELECT m.model_name, s.base_url, s.api_key_ciphertext
			FROM lx_ai_supplier_model m
			JOIN lx_ai_supplier s ON s.tenant_id = m.tenant_id AND s.id = m.supplier_id
			WHERE m.tenant_id = ? AND m.id = ? AND m.enabled = TRUE AND s.enabled = TRUE
			""", (result, rowNumber) -> new ProviderRow(result.getString("model_name"),
				result.getString("base_url"), result.getString("api_key_ciphertext")), tenantId, modelId);
		String endpoint = row.baseUrl().replaceAll("/+$", "");
		if (!endpoint.endsWith("/chat/completions")) {
			endpoint += "/chat/completions";
		}
		String apiKey = SecretCipher.fromBase64Key(this.secretsMasterKey).decrypt(row.apiKeyCiphertext());
		ChatCompletionResult result = this.client.complete(URI.create(endpoint), apiKey, row.modelName(),
			messages.stream().map(message -> new ChatMessage(message.role(), message.content())).toList());
		return new ChatCompletionView(result.content(), result.inputTokens(), result.outputTokens());
	}

	private record ProviderRow(String modelName, String baseUrl, String apiKeyCiphertext) { }
}
