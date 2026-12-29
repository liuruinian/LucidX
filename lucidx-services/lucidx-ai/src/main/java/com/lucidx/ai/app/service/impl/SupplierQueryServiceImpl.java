package com.lucidx.ai.app.service.impl;

import java.util.List;

import com.lucidx.ai.app.service.SupplierQueryService;
import com.lucidx.ai.app.service.SupplierResult;
import com.lucidx.ai.domain.supplier.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupplierQueryServiceImpl implements SupplierQueryService {
	private final JdbcTemplate jdbcTemplate;

	public SupplierQueryServiceImpl(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	@Transactional(readOnly = true)
	public List<SupplierResult> list(Long tenantId) {
		return this.jdbcTemplate.query("""
			SELECT id, tenant_id, name, base_url, enabled, api_key_suffix
			FROM lx_ai_supplier WHERE tenant_id = ? ORDER BY name, id
			""", (result, rowNumber) -> new Supplier(result.getObject("id", java.util.UUID.class),
				result.getLong("tenant_id"), result.getString("name"), result.getString("base_url"),
				result.getBoolean("enabled"), result.getString("api_key_suffix")), tenantId).stream()
			.map(SupplierResult::from).toList();
	}
}
