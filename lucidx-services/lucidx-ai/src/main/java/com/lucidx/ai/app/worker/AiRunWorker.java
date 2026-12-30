package com.lucidx.ai.app.worker;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.ChatMessageRequest;
import com.lucidx.ai.app.service.ModelChatService;
import com.lucidx.ai.domain.gateway.RunEventStore;
import com.lucidx.ai.domain.gateway.RunTaskQueue;
import com.lucidx.ai.domain.run.RunEvent;
import com.lucidx.ai.domain.run.RunTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** One bounded, idempotent worker pass over Redis Stream tasks. */
@Component
public class AiRunWorker {
	private static final Logger log = LoggerFactory.getLogger(AiRunWorker.class);
	private final RunTaskQueue queue;
	private final RunEventStore events;
	private final ModelChatService modelChat;
	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;

	public AiRunWorker(RunTaskQueue queue, RunEventStore events, ModelChatService modelChat,
		JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
		this.queue = queue;
		this.events = events;
		this.modelChat = modelChat;
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
	}

	public int processOnce(String group, String consumer, int limit) {
		return processTasks(this.queue.claim(group, consumer, limit), group);
	}

	public int recoverStale(String group, String consumer, long minIdleMs, int limit) {
		return processTasks(this.queue.claimStale(group, consumer, minIdleMs, limit), group);
	}

	private int processTasks(List<RunTask> tasks, String group) {
		for (RunTask task : tasks) {
			process(task, group);
		}
		return tasks.size();
	}

	private void process(RunTask task, String group) {
		this.heartbeat(task.runId());
		try {
			JsonNode payload = this.objectMapper.readTree(task.payload());
			UUID agentId = UUID.fromString(payload.path("agentId").asText());
			String content = payload.path("content").asText();
			RunContext context = findRunContext(task.runId(), agentId);
			this.events.append(new RunEvent("", task.runId(), 0, "meta", "{\"runId\":\"" + task.runId() + "\"}"));
			var response = this.modelChat.complete(context.tenantId(), context.modelId(),
				List.of(new ChatMessageRequest("system", context.systemPrompt()),
					new ChatMessageRequest("user", content)));
			this.events.append(new RunEvent("", task.runId(), 1, "content.delta", response.content()));
			this.events.append(new RunEvent("", task.runId(), 2, "done", "{\"status\":\"completed\"}"));
			this.jdbcTemplate.update("""
				UPDATE lx_ai_session_message SET content = ?, status = 'COMPLETED'
				WHERE run_id = ? AND role = 'ASSISTANT'
				""", response.content(), UUID.fromString(task.runId()));
			this.jdbcTemplate.update("UPDATE lx_ai_run_outbox SET status = 'ACKED', updated_at = CURRENT_TIMESTAMP "
				+ "WHERE run_id = ?", UUID.fromString(task.runId()));
		}
		catch (RuntimeException failure) {
			log.warn("AI worker failed runId={} exception={}", task.runId(), failure.toString());
			this.jdbcTemplate.update("""
				UPDATE lx_ai_run_outbox SET attempts = attempts + 1,
					status = CASE WHEN attempts + 1 >= 3 THEN 'DEAD' ELSE 'PENDING' END,
					next_attempt_at = CASE WHEN attempts + 1 >= 3 THEN CURRENT_TIMESTAMP
						ELSE CURRENT_TIMESTAMP + ((POWER(2, attempts))::int * INTERVAL '1 second') END,
					dead_letter_reason = CASE WHEN attempts + 1 >= 3 THEN ? ELSE NULL END,
					updated_at = CURRENT_TIMESTAMP WHERE run_id = ?
				""", failure.getClass().getSimpleName(), UUID.fromString(task.runId()));
			this.jdbcTemplate.update("""
				UPDATE lx_ai_session_message SET status = CASE WHEN EXISTS (
					SELECT 1 FROM lx_ai_run_outbox WHERE run_id = ? AND status = 'DEAD'
				) THEN 'FAILED' ELSE 'PENDING' END
				WHERE run_id = ? AND role = 'ASSISTANT'
				""", UUID.fromString(task.runId()), UUID.fromString(task.runId()));
		}
		finally {
			this.queue.acknowledge(group, task.taskId());
		}
	}

	private void heartbeat(String runId) {
		this.jdbcTemplate.update("""
			UPDATE lx_ai_run_outbox SET heartbeat_at = CURRENT_TIMESTAMP,
				claimed_at = COALESCE(claimed_at, CURRENT_TIMESTAMP), claimed_by = COALESCE(claimed_by, ?)
			WHERE run_id = ?
			""", Thread.currentThread().getName(), UUID.fromString(runId));
	}

	private RunContext findRunContext(String runId, UUID agentId) {
		return this.jdbcTemplate.queryForObject("""
			SELECT a.tenant_id, ar.model_id, ar.system_prompt FROM lx_ai_agent a
			JOIN lx_ai_agent_revision ar ON ar.tenant_id = a.tenant_id AND ar.agent_id = a.id
			WHERE a.id = ? AND a.published_revision = ar.revision
			""", (result, rowNumber) -> new RunContext(result.getLong("tenant_id"),
				result.getObject("model_id", UUID.class), result.getString("system_prompt")), agentId);
	}

	private record RunContext(Long tenantId, UUID modelId, String systemPrompt) { }
}
