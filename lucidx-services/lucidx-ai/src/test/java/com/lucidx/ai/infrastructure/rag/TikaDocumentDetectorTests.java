package com.lucidx.ai.infrastructure.rag;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TikaDocumentDetectorTests {
	@Test
	void detectWhenMarkdownContentUsesMarkdownExtensionReturnsTextType() {
		String type = new TikaDocumentDetector().detect(
			new ByteArrayInputStream("# heading".getBytes(StandardCharsets.UTF_8)), "notes.md");

		assertThat(type).isEqualTo("text/markdown");
	}
}
