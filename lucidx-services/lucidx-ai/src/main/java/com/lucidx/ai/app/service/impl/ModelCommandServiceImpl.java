package com.lucidx.ai.app.service.impl;

import java.util.UUID;

import com.lucidx.ai.app.service.ModelCommandService;
import com.lucidx.ai.app.service.ModelResult;
import com.lucidx.ai.domain.model.ModelDefinition;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ModelCommandServiceImpl implements ModelCommandService {
	private final JdbcTemplate jdbcTemplate;

	public ModelCommandServiceImpl(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	@Transactional
	public ModelResult create(Long tenantId, UUID supplierId, String modelName, String modelType,
		Integer contextWindow) {
		ModelDefinition.validate(modelName, modelType);
		if (contextWindow != null && (contextWindow < 1 || contextWindow > 10_000_000)) {
			throw new IllegalArgumentException("上下文窗口不合法");
		}
		UUID id = UUID.randomUUID();
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_supplier_model
			(id, tenant_id, supplier_id, model_name, model_type, context_window)
			VALUES (?, ?, ?, ?, ?, ?)
			""", id, tenantId, supplierId, modelName, modelType, contextWindow);
		return new ModelResult(id, tenantId, supplierId, modelName, modelType, contextWindow, true);
	}

	@Override
	@Transactional
	public ModelResult update(Long tenantId, UUID id, UUID supplierId, String modelName, String modelType,
		Integer contextWindow) {
		ModelDefinition.validate(modelName, modelType);
		this.jdbcTemplate.update("UPDATE lx_ai_supplier_model SET supplier_id = ?, model_name = ?, model_type = ?, "
			+ "context_window = ?, updated_at = CURRENT_TIMESTAMP WHERE tenant_id = ? AND id = ?",
			supplierId, modelName, modelType, contextWindow, tenantId, id);
		return new ModelResult(id, tenantId, supplierId, modelName, modelType, contextWindow, true);
	}

	@Override
	@Transactional
	public void delete(Long tenantId, UUID id) {
		this.jdbcTemplate.update("DELETE FROM lx_ai_supplier_model WHERE tenant_id = ? AND id = ?", tenantId, id);
	}
}
