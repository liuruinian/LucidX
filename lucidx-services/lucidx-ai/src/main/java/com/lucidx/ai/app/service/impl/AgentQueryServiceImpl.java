package com.lucidx.ai.app.service.impl;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.lucidx.ai.app.service.AgentQueryService;
import com.lucidx.ai.app.service.AgentResult;
import com.lucidx.ai.app.service.PublicAgentResult;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AgentQueryServiceImpl implements AgentQueryService {
	private final JdbcTemplate jdbcTemplate;

	public AgentQueryServiceImpl(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	@Transactional(readOnly = true)
	public List<AgentResult> list(Long tenantId) {
		return this.jdbcTemplate.query("""
			SELECT id, tenant_id, name, slug, draft_revision, published_revision, public_uuid,
				memory_enabled, enabled FROM lx_ai_agent WHERE tenant_id = ? ORDER BY name, id
			""", (result, rowNumber) -> new AgentResult(result.getObject("id", UUID.class),
				result.getLong("tenant_id"), result.getString("name"), result.getString("slug"),
				result.getInt("draft_revision"), (Integer) result.getObject("published_revision"),
				(UUID) result.getObject("public_uuid"), result.getBoolean("memory_enabled"),
				result.getBoolean("enabled")), tenantId);
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<PublicAgentResult> findPublic(UUID publicUuid) {
		List<PublicAgentResult> results = this.jdbcTemplate.query("""
			SELECT public_uuid, name, enabled FROM lx_ai_agent
			WHERE public_uuid = ? AND published_revision IS NOT NULL AND enabled = TRUE
			""", (result, rowNumber) -> new PublicAgentResult(
				result.getObject("public_uuid", UUID.class), result.getString("name"),
				result.getBoolean("enabled")), publicUuid);
		return results.stream().findFirst();
	}
}
