package com.lucidx.ai.app.service;

public interface SupplierCommandService {
	SupplierResult create(Long tenantId, String name, String baseUrl, String apiKey);
}
