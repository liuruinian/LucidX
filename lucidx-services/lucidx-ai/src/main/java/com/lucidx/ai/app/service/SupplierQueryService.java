package com.lucidx.ai.app.service;

import java.util.List;

public interface SupplierQueryService {
	List<SupplierResult> list(Long tenantId);
}
