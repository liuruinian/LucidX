package com.lucidx.ai.adapter.stream;

import java.util.List;

import com.lucidx.ai.app.service.RunEventQueryService;
import com.lucidx.ai.app.service.RunEventResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AiRunSseControllerTests {
	@Test
	void resumeWhenLastEventIdIsProvidedEmitsRecoverableEventIds() {
		RunEventQueryService query = (runId, lastEventId, limit) -> List.of(
			new RunEventResult("1002-0", runId, 1, "content.delta", "hello"));
		AiRunSseController controller = new AiRunSseController(query);

		assertThat(controller.resume("run-1", "1001-0", 10).collectList().block())
			.singleElement()
			.satisfies(event -> {
				assertThat(event.id()).isEqualTo("1002-0");
				assertThat(event.event()).isEqualTo("content.delta");
				assertThat(event.data()).isEqualTo("hello");
			});
	}
}
