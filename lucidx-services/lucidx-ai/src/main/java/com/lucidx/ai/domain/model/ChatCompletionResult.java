package com.lucidx.ai.domain.model;

public record ChatCompletionResult(String content, Long inputTokens, Long outputTokens) { }
