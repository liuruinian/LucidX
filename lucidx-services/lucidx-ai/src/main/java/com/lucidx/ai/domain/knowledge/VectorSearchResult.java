package com.lucidx.ai.domain.knowledge;

public record VectorSearchResult(String documentId, int chunkIndex, float score, String text) { }
