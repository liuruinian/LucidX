package com.lucidx.ai.app.service;

public interface SupplierCommandService {
	SupplierResult create(Long tenantId, String name, String baseUrl, String apiKey);
	SupplierResult update(Long tenantId, java.util.UUID id, String name, String baseUrl, String apiKey);
	void delete(Long tenantId, java.util.UUID id);
}
