package com.lucidx.ai.app.service;

import java.util.List;
import java.util.Map;

import com.lucidx.ai.app.service.impl.ToolLoopServiceImpl;
import com.lucidx.ai.domain.gateway.ToolExecutor;
import com.lucidx.ai.domain.run.ToolCall;
import com.lucidx.ai.domain.run.ToolResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ToolLoopServiceTests {
	@Test
	void executeWhenToolThrowsReturnsFailureEventAndContinues() {
		ToolLoopService service = new ToolLoopServiceImpl();
		ToolExecutor executor = call -> {
			if ("bad".equals(call.name())) throw new IllegalStateException();
			return new ToolResult(call.callId(), call.name(), true, "ok");
		};
		List<ToolResult> results = service.execute(List.of(
			new ToolCall("1", "bad", Map.of()), new ToolCall("2", "good", Map.of())), executor, 2);

		assertThat(results).extracting(ToolResult::success).containsExactly(false, true);
	}

	@Test
	void executeWhenCallsExceedBudgetRejectsLoop() {
		assertThatThrownBy(() -> new ToolLoopServiceImpl().execute(
			List.of(new ToolCall("1", "one", Map.of()), new ToolCall("2", "two", Map.of())),
			call -> new ToolResult(call.callId(), call.name(), true, "ok"), 1))
			.isInstanceOf(IllegalArgumentException.class);
	}
}
