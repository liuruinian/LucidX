package com.lucidx.ai.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelDefinitionTests {
	@Test
	void validateWhenModelNameContainsWhitespaceRejectsIt() {
		assertThatThrownBy(() -> ModelDefinition.validate("gpt 4", "CHAT"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void validateWhenModelTypeIsUnknownRejectsIt() {
		assertThatThrownBy(() -> ModelDefinition.validate("gpt-4", "IMAGE"))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
