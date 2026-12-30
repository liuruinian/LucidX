package com.lucidx.ai.app.service.impl;

import java.util.UUID;

import com.lucidx.ai.app.service.AgentCommandService;
import com.lucidx.ai.app.service.AgentResult;
import com.lucidx.ai.domain.agent.AgentRevision;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AgentCommandServiceImpl implements AgentCommandService {
	private final JdbcTemplate jdbcTemplate;

	public AgentCommandServiceImpl(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	@Override
	@Transactional
	public AgentResult create(Long tenantId, String name, String slug, String systemPrompt,
		boolean memoryEnabled) {
		UUID id = UUID.randomUUID();
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_agent (id, tenant_id, name, slug, draft_revision, memory_enabled)
			VALUES (?, ?, ?, ?, 1, ?)
			""", id, tenantId, name, slug, memoryEnabled);
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_agent_revision (id, tenant_id, agent_id, revision, system_prompt)
			VALUES (?, ?, ?, 1, ?)
			""", UUID.randomUUID(), tenantId, id, systemPrompt);
		return new AgentResult(id, tenantId, name, slug, 1, null, null, memoryEnabled, true);
	}

	@Override
	@Transactional
	public AgentResult publish(Long tenantId, UUID agentId) {
		AgentRow agent = this.jdbcTemplate.queryForObject("""
			SELECT id, tenant_id, name, slug, draft_revision, published_revision,
				public_uuid, memory_enabled, enabled
			FROM lx_ai_agent WHERE tenant_id = ? AND id = ? FOR UPDATE
			""", (result, rowNumber) -> new AgentRow(result.getObject("id", UUID.class),
				result.getLong("tenant_id"), result.getString("name"), result.getString("slug"),
				result.getInt("draft_revision"), (Integer) result.getObject("published_revision"),
				(UUID) result.getObject("public_uuid"), result.getBoolean("memory_enabled"),
				result.getBoolean("enabled")), tenantId, agentId);
		if (!agent.enabled()) {
			throw new IllegalStateException("停用 Agent 不能发布");
		}
		UUID publicUuid = UUID.randomUUID();
		this.jdbcTemplate.update("""
			UPDATE lx_ai_agent SET published_revision = draft_revision, public_uuid = ?, updated_at = CURRENT_TIMESTAMP
			WHERE tenant_id = ? AND id = ?
			""", publicUuid, tenantId, agentId);
		this.jdbcTemplate.update("""
			UPDATE lx_ai_agent_revision SET published_at = CURRENT_TIMESTAMP
			WHERE tenant_id = ? AND agent_id = ? AND revision = ?
			""", tenantId, agentId, agent.draftRevision());
		return new AgentResult(agent.id(), agent.tenantId(), agent.name(), agent.slug(), agent.draftRevision(),
			agent.draftRevision(), publicUuid, agent.memoryEnabled(), true);
	}

	@Override
	@Transactional
	public AgentResult update(Long tenantId, UUID id, String name, String slug, String systemPrompt,
		boolean memoryEnabled) {
		AgentRow agent = this.jdbcTemplate.queryForObject("SELECT id, tenant_id, name, slug, draft_revision, "
			+ "published_revision, public_uuid, memory_enabled, enabled FROM lx_ai_agent WHERE tenant_id = ? AND id = ?",
			(result, rowNumber) -> new AgentRow(result.getObject("id", UUID.class), result.getLong("tenant_id"),
				result.getString("name"), result.getString("slug"), result.getInt("draft_revision"),
				(Integer) result.getObject("published_revision"), (UUID) result.getObject("public_uuid"),
				result.getBoolean("memory_enabled"), result.getBoolean("enabled")), tenantId, id);
		int revision = agent.draftRevision() + 1;
		this.jdbcTemplate.update("UPDATE lx_ai_agent SET name = ?, slug = ?, memory_enabled = ?, draft_revision = ?, "
			+ "updated_at = CURRENT_TIMESTAMP WHERE tenant_id = ? AND id = ?", name, slug, memoryEnabled, revision,
			tenantId, id);
		this.jdbcTemplate.update("INSERT INTO lx_ai_agent_revision(id, tenant_id, agent_id, revision, system_prompt) "
			+ "VALUES (?, ?, ?, ?, ?)", UUID.randomUUID(), tenantId, id, revision, systemPrompt);
		return new AgentResult(id, tenantId, name, slug, revision, agent.publishedRevision(), agent.publicUuid(),
			memoryEnabled, agent.enabled());
	}

	@Override
	@Transactional
	public void delete(Long tenantId, UUID id) {
		this.jdbcTemplate.update("DELETE FROM lx_ai_agent WHERE tenant_id = ? AND id = ?", tenantId, id);
	}

	private record AgentRow(UUID id, Long tenantId, String name, String slug, int draftRevision,
		Integer publishedRevision, UUID publicUuid, boolean memoryEnabled, boolean enabled) { }
}
