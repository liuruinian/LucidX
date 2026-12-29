package com.lucidx.ai.domain.knowledge;

import java.util.ArrayList;
import java.util.List;

/** Split text into bounded, overlapping chunks for a later embedding pipeline. */
public final class DocumentChunker {
	private DocumentChunker() { }

	public static List<String> split(String text, int maxCharacters, int overlapCharacters) {
		if (text == null || text.isBlank()) {
			return List.of();
		}
		if (maxCharacters < 1 || overlapCharacters < 0 || overlapCharacters >= maxCharacters) {
			throw new IllegalArgumentException("分片边界不合法");
		}
		List<String> chunks = new ArrayList<>();
		int start = 0;
		while (start < text.length()) {
			int end = Math.min(text.length(), start + maxCharacters);
			chunks.add(text.substring(start, end));
			if (end == text.length()) {
				break;
			}
			start = end - overlapCharacters;
		}
		return List.copyOf(chunks);
	}
}
