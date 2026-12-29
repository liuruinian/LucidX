package com.lucidx.ai.app.service.impl;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.PublicChatService;
import com.lucidx.ai.app.service.PublicSendResult;
import com.lucidx.ai.app.service.PublicVisitorResult;
import com.lucidx.ai.app.service.RunEventQueryService;
import com.lucidx.ai.app.service.RunEventResult;
import com.lucidx.ai.infrastructure.security.VisitorTokenService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PublicChatServiceImpl implements PublicChatService {
	private final JdbcTemplate jdbcTemplate;
	private final VisitorTokenService tokens;
	private final RunEventQueryService events;

	public PublicChatServiceImpl(JdbcTemplate jdbcTemplate, VisitorTokenService tokens,
		RunEventQueryService events) {
		this.jdbcTemplate = jdbcTemplate;
		this.tokens = tokens;
		this.events = events;
	}

	@Override
	@Transactional
	public PublicVisitorResult registerVisitor(UUID agentUuid) {
		AgentOwner agent = agent(agentUuid);
		UUID visitorId = UUID.randomUUID();
		long expires = Instant.now().plusSeconds(1800).getEpochSecond();
		String token = this.tokens.issue(visitorId, agent.id(), expires);
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_visitor (id, tenant_id, agent_id, token_hash, expires_at)
			VALUES (?, ?, ?, ?, to_timestamp(?))
			""", visitorId, agent.tenantId(), agent.id(), VisitorTokenService.hash(token), expires);
		return new PublicVisitorResult(visitorId, token, expires);
	}

	@Override
	@Transactional
	public PublicSendResult send(UUID agentUuid, String token, UUID sessionId, String content,
		String idempotencyKey) {
		if (content == null || content.isBlank() || content.length() > 32_000 || idempotencyKey == null
				|| idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
			throw new IllegalArgumentException("公开消息参数不合法");
		}
		AgentOwner agent = agent(agentUuid);
		VisitorOwner visitor = visitor(token, agent);
		UUID actualSession = sessionId == null ? createSession(agent, visitor) : verifySession(sessionId, agent, visitor);
		List<ExistingMessage> existing = this.jdbcTemplate.query("""
			SELECT id, run_id FROM lx_ai_session_message
			WHERE tenant_id = ? AND session_id = ? AND idempotency_key = ? AND role = 'USER'
			""", (result, rowNumber) -> new ExistingMessage(result.getObject("id", UUID.class),
				(UUID) result.getObject("run_id")), agent.tenantId(), actualSession, idempotencyKey);
		if (!existing.isEmpty()) {
			ExistingMessage row = existing.getFirst();
			UUID assistant = this.jdbcTemplate.queryForObject("""
				SELECT id FROM lx_ai_session_message WHERE tenant_id = ? AND session_id = ? AND run_id = ?
				AND role = 'ASSISTANT' ORDER BY created_at LIMIT 1
				""", UUID.class, agent.tenantId(), actualSession, row.runId());
			return new PublicSendResult(actualSession, row.runId(), row.id(), assistant, true);
		}
		UUID runId = UUID.randomUUID();
		UUID userMessage = UUID.randomUUID();
		UUID assistantMessage = UUID.randomUUID();
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_session_message
			(id, tenant_id, session_id, role, content, status, run_id, idempotency_key)
			VALUES (?, ?, ?, 'USER', ?, 'COMPLETED', ?, ?)
			""", userMessage, agent.tenantId(), actualSession, content, runId, idempotencyKey);
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_session_message
			(id, tenant_id, session_id, role, content, status, run_id)
			VALUES (?, ?, ?, 'ASSISTANT', '', 'PENDING', ?)
			""", assistantMessage, agent.tenantId(), actualSession, runId);
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_run_outbox
			(id, tenant_id, run_id, session_id, message_id, payload, status)
			VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), 'PENDING')
			""", UUID.randomUUID(), agent.tenantId(), runId, actualSession, assistantMessage,
			"{\"agentId\":\"" + agent.id() + "\",\"content\":\"" + escapeJson(content) + "\"}");
		return new PublicSendResult(actualSession, runId, userMessage, assistantMessage, false);
	}

	@Override
	@Transactional(readOnly = true)
	public List<RunEventResult> resume(String token, UUID sessionId, String lastEventId, int limit) {
		SessionOwner session = session(sessionId, token);
		UUID runId = this.jdbcTemplate.queryForObject("""
			SELECT run_id FROM lx_ai_session_message WHERE tenant_id = ? AND session_id = ?
			AND role = 'ASSISTANT' ORDER BY created_at DESC LIMIT 1
			""", UUID.class, session.tenantId(), sessionId);
		return this.events.readAfter(runId.toString(), lastEventId, limit);
	}

	@Override
	@Transactional
	public void stop(String token, UUID sessionId) {
		SessionOwner session = session(sessionId, token);
		this.jdbcTemplate.update("UPDATE lx_ai_session SET status = 'ABORTED', updated_at = CURRENT_TIMESTAMP "
			+ "WHERE tenant_id = ? AND id = ?", session.tenantId(), sessionId);
		this.jdbcTemplate.update("UPDATE lx_ai_session_message SET status = 'ABORTED' "
			+ "WHERE tenant_id = ? AND session_id = ? AND status IN ('PENDING','STREAMING')",
			session.tenantId(), sessionId);
	}

	private AgentOwner agent(UUID publicUuid) {
		return this.jdbcTemplate.queryForObject("""
			SELECT id, tenant_id FROM lx_ai_agent
			WHERE public_uuid = ? AND published_revision IS NOT NULL AND enabled = TRUE
			""", (result, rowNumber) -> new AgentOwner(result.getObject("id", UUID.class),
				result.getLong("tenant_id")), publicUuid);
	}

	private VisitorOwner visitor(String token, AgentOwner agent) {
		VisitorTokenService.TokenClaims claims = this.tokens.verify(token);
		if (!claims.agentId().equals(agent.id())) {
			throw new IllegalArgumentException("访客令牌不属于 Agent");
		}
		return this.jdbcTemplate.queryForObject("""
			SELECT id, tenant_id FROM lx_ai_visitor WHERE id = ? AND tenant_id = ? AND agent_id = ?
			AND token_hash = ? AND expires_at > CURRENT_TIMESTAMP
			""", (result, rowNumber) -> new VisitorOwner(result.getObject("id", UUID.class),
				result.getLong("tenant_id")), claims.visitorId(), agent.tenantId(), agent.id(),
			VisitorTokenService.hash(token));
	}

	private UUID createSession(AgentOwner agent, VisitorOwner visitor) {
		UUID id = UUID.randomUUID();
		this.jdbcTemplate.update("""
			INSERT INTO lx_ai_session (id, tenant_id, agent_id, visitor_id, status)
			VALUES (?, ?, ?, ?, 'ACTIVE')
			""", id, agent.tenantId(), agent.id(), visitor.id());
		return id;
	}

	private UUID verifySession(UUID sessionId, AgentOwner agent, VisitorOwner visitor) {
		Integer count = this.jdbcTemplate.queryForObject("""
			SELECT COUNT(*) FROM lx_ai_session WHERE id = ? AND tenant_id = ? AND agent_id = ? AND visitor_id = ?
			""", Integer.class, sessionId, agent.tenantId(), agent.id(), visitor.id());
		if (count == null || count != 1) throw new IllegalArgumentException("会话归属不正确");
		return sessionId;
	}

	private SessionOwner session(UUID sessionId, String token) {
		VisitorTokenService.TokenClaims claims = this.tokens.verify(token);
		return this.jdbcTemplate.queryForObject("""
			SELECT s.tenant_id FROM lx_ai_session s WHERE s.id = ? AND s.visitor_id = ?
			""", (result, rowNumber) -> new SessionOwner(result.getLong("tenant_id")), sessionId, claims.visitorId());
	}

	private static String escapeJson(String value) {
		return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
	}

	private record AgentOwner(UUID id, Long tenantId) { }
	private record VisitorOwner(UUID id, Long tenantId) { }
	private record SessionOwner(Long tenantId) { }
	private record ExistingMessage(UUID id, UUID runId) { }
}
