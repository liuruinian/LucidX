package com.lucidx.ai.infrastructure.model;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import com.lucidx.ai.domain.model.ChatMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Live provider checks are opt-in and receive credentials only from the process environment. */
@EnabledIfEnvironmentVariable(named = "LUCIDX_LIVE_PROVIDER_TEST", matches = "true")
class LiveProviderCompatibilityTest {
	@Test
	void teleagiWhenCredentialsAreProvidedReturnsACompletion() {
		String key = requireEnvironment("LUCIDX_TELEAGI_KEY");
		String base = System.getenv().getOrDefault("LUCIDX_TELEAGI_BASE",
			"https://openapi.teleagi.cn/aipaas/telechat3-438b-a24b");
		OpenAiCompatibleChatClient client = new OpenAiCompatibleChatClient(JsonMapper.builder().build(),
			Duration.ofSeconds(30));
		var result = client.complete(URI.create(base + "/v1/chat/completions"), key, "TeleChat3-438B-A24B",
			List.of(new ChatMessage("user", "ping")));
		assertThat(result.content()).isNotBlank();
	}

	@Test
	void stepfunWhenCredentialsAreProvidedReturnsACompletion() {
		String key = requireEnvironment("LUCIDX_STEPFUN_KEY");
		String model = System.getenv().getOrDefault("LUCIDX_STEPFUN_MODEL", "step-3.5-flash");
		OpenAiCompatibleChatClient client = new OpenAiCompatibleChatClient(JsonMapper.builder().build(),
			Duration.ofSeconds(30));
		var result = client.complete(URI.create("https://api.stepfun.com/v1/chat/completions"), key, model,
			List.of(new ChatMessage("user", "ping")));
		assertThat(result.content()).isNotBlank();
	}

	private static String requireEnvironment(String name) {
		String value = System.getenv(name);
		if (value == null || value.isBlank()) {
			throw new IllegalStateException(name + " 未设置");
		}
		return value;
	}
}
