package com.lucidx.ai.app.service;

import java.util.UUID;

public record KnowledgeBaseResult(UUID id, Long tenantId, String name, String collectionName, boolean enabled) { }
