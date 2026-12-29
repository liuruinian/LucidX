package com.lucidx.ai.app.service;

import java.util.List;

public interface ModelQueryService {
	List<ModelResult> list(Long tenantId);
}
