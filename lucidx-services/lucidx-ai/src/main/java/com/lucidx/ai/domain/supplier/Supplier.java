package com.lucidx.ai.domain.supplier;

import java.util.UUID;

/** Supplier aggregate snapshot. Secret material is intentionally absent. */
public record Supplier(UUID id, Long tenantId, String name, String baseUrl, boolean enabled, String keySuffix) {
	public Supplier {
		if (id == null || tenantId == null || name == null || baseUrl == null || keySuffix == null
				|| tenantId <= 0 || name.isBlank() || baseUrl.isBlank()) {
			throw new IllegalArgumentException("供应商字段不合法");
		}
	}
}
