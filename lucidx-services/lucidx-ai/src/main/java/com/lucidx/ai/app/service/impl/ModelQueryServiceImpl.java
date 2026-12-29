package com.lucidx.ai.app.service.impl;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.ModelQueryService;
import com.lucidx.ai.app.service.ModelResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ModelQueryServiceImpl implements ModelQueryService {
	private final JdbcTemplate jdbcTemplate;

	public ModelQueryServiceImpl(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	@Transactional(readOnly = true)
	public List<ModelResult> list(Long tenantId) {
		return this.jdbcTemplate.query("""
			SELECT id, tenant_id, supplier_id, model_name, model_type, context_window, enabled
			FROM lx_ai_supplier_model WHERE tenant_id = ? ORDER BY model_name, id
			""", (result, rowNumber) -> new ModelResult(result.getObject("id", UUID.class),
				result.getLong("tenant_id"), result.getObject("supplier_id", UUID.class),
				result.getString("model_name"), result.getString("model_type"),
				(Integer) result.getObject("context_window"), result.getBoolean("enabled")), tenantId);
	}
}
