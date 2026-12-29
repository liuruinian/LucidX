package com.lucidx.ai.app.service;

import java.util.UUID;

public record KnowledgeSearchResult(UUID documentId, int chunkIndex, double score, String text) { }
