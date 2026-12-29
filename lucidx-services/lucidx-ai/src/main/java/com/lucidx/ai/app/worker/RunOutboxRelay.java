package com.lucidx.ai.app.worker;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.domain.gateway.RunTaskQueue;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Relay pending database outbox rows into Redis Stream tasks. */
@Component
public class RunOutboxRelay {
	private final JdbcTemplate jdbcTemplate;
	private final RunTaskQueue queue;

	public RunOutboxRelay(JdbcTemplate jdbcTemplate, RunTaskQueue queue) {
		this.jdbcTemplate = jdbcTemplate;
		this.queue = queue;
	}

	@Transactional
	public int relay(int limit) {
		if (limit < 1 || limit > 100) throw new IllegalArgumentException("relay limit 不合法");
		List<OutboxRow> rows = this.jdbcTemplate.query("""
			SELECT id, run_id, payload FROM lx_ai_run_outbox
			WHERE status = 'PENDING' AND next_attempt_at <= CURRENT_TIMESTAMP
			ORDER BY created_at FOR UPDATE SKIP LOCKED LIMIT ?
			""", (result, rowNumber) -> new OutboxRow(result.getObject("id", UUID.class),
				(UUID) result.getObject("run_id"), result.getString("payload")), limit);
		for (OutboxRow row : rows) {
			this.queue.enqueue(row.runId().toString(), row.payload());
			this.jdbcTemplate.update("""
				UPDATE lx_ai_run_outbox SET status = 'SENT', attempts = attempts + 1,
					updated_at = CURRENT_TIMESTAMP WHERE id = ?
				""", row.id());
		}
		return rows.size();
	}

	private record OutboxRow(UUID id, UUID runId, String payload) { }
}
