package com.lucidx.ai.infrastructure.model;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import com.lucidx.ai.domain.model.ChatMessage;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAiCompatibleChatClientTests {
	@Test
	void completeWhenEndpointIsNotHttpsRejectsItBeforeNetwork() {
		OpenAiCompatibleChatClient client = new OpenAiCompatibleChatClient(JsonMapper.builder().build(),
			Duration.ofSeconds(2));
		assertThatThrownBy(() -> client.complete(URI.create("http://example.com/v1/chat/completions"), "key", "model",
			List.of(new ChatMessage("user", "ping"))))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
