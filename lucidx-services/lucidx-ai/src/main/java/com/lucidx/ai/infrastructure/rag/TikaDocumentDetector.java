package com.lucidx.ai.infrastructure.rag;

import java.io.IOException;
import java.io.InputStream;

import org.apache.tika.Tika;

/** Detect uploaded document content before a parser is selected. */
public final class TikaDocumentDetector {
	private final Tika tika = new Tika();

	public String detect(InputStream input, String fileName) {
		try {
			return this.tika.detect(input, fileName);
		}
		catch (IOException failure) {
			throw new IllegalArgumentException("文档类型检测失败", failure);
		}
	}
}
