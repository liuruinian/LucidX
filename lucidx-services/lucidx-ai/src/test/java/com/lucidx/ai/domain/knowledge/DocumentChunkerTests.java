package com.lucidx.ai.domain.knowledge;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentChunkerTests {
	@Test
	void splitWhenTextExceedsLimitPreservesOverlap() {
		assertThat(DocumentChunker.split("abcdefghij", 4, 1))
			.containsExactly("abcd", "defg", "ghij");
	}

	@Test
	void splitWhenOverlapIsNotSmallerThanChunkRejectsConfiguration() {
		assertThatThrownBy(() -> DocumentChunker.split("abc", 2, 2))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
