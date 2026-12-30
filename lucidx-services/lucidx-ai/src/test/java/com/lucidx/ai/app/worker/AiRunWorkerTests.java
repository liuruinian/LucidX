package com.lucidx.ai.app.worker;

import com.lucidx.ai.domain.gateway.RunEventStore;
import com.lucidx.ai.domain.gateway.RunTaskQueue;
import com.lucidx.ai.domain.run.RunTask;
import com.lucidx.ai.app.service.ModelChatService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiRunWorkerTests {
	@Test
	void relayWhenLimitIsZeroRejectsIt() {
		assertThatThrownBy(() -> new RunOutboxRelay(null, null).relay(0))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void processWhenPayloadFailsRequeuesBeforeDeadLetterLimit() {
		RunTaskQueue queue = mock(RunTaskQueue.class);
		RunEventStore events = mock(RunEventStore.class);
		ModelChatService modelChat = mock(ModelChatService.class);
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		String runId = UUID.randomUUID().toString();
		when(queue.claim("group", "consumer", 10)).thenReturn(List.of(
			new RunTask("1-0", runId, "{\"agentId\":\"invalid\",\"content\":\"hello\"}")));

		AiRunWorker worker = new AiRunWorker(queue, events, modelChat, jdbcTemplate, JsonMapper.builder().build());

		worker.processOnce("group", "consumer", 10);

		var sql = org.mockito.ArgumentCaptor.forClass(String.class);
		verify(jdbcTemplate, atLeastOnce()).update(sql.capture(), any(Object[].class));
		assertThat(sql.getAllValues()).anyMatch(value -> value.contains("status = CASE")
			&& value.contains("'PENDING'") && value.contains("next_attempt_at"));
	}
}
