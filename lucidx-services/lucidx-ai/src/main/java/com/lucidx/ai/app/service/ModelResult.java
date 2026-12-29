package com.lucidx.ai.app.service;

import java.util.UUID;

public record ModelResult(UUID id, Long tenantId, UUID supplierId, String modelName, String modelType,
		Integer contextWindow, boolean enabled) { }
