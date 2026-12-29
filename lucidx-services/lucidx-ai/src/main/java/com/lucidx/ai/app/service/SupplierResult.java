package com.lucidx.ai.app.service;

import java.util.UUID;

import com.lucidx.ai.domain.supplier.Supplier;

/** Application projection used by web adapters. */
public record SupplierResult(UUID id, Long tenantId, String name, String baseUrl, boolean enabled,
		String keySuffix) {
	public static SupplierResult from(Supplier supplier) {
		return new SupplierResult(supplier.id(), supplier.tenantId(), supplier.name(), supplier.baseUrl(),
			supplier.enabled(), supplier.keySuffix());
	}
}
