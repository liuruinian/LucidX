package com.lucidx.ai.app.service;

import java.util.UUID;

public interface ModelCommandService {
	ModelResult create(Long tenantId, UUID supplierId, String modelName, String modelType, Integer contextWindow);
	ModelResult update(Long tenantId, UUID id, UUID supplierId, String modelName, String modelType, Integer contextWindow);
	void delete(Long tenantId, UUID id);
}
