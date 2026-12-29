package com.lucidx.ai.infrastructure.security;

import java.util.UUID;

import com.lucidx.ai.config.AiProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VisitorTokenServiceTests {
	@Test
	void verifyWhenTokenIsTamperedRejectsIt() {
		AiProperties properties = new AiProperties();
		properties.setPublicTokenSecret("test-secret");
		VisitorTokenService service = new VisitorTokenService(properties);
		String token = service.issue(UUID.randomUUID(), UUID.randomUUID(), System.currentTimeMillis() / 1000 + 60);

		assertThat(service.verify(token).visitorId()).isNotNull();
		assertThatThrownBy(() -> service.verify(token + "x")).isInstanceOf(IllegalArgumentException.class);
}
}
