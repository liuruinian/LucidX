package com.lucidx.ai.adapter.publicapi;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.PublicChatService;
import com.lucidx.ai.app.service.RunEventResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PublicChatSseControllerTests {
	@Test
	void streamWhenLastEventIdIsProvidedEmitsRecoverableEvent() {
		PublicChatService service = mock(PublicChatService.class);
		UUID sessionId = UUID.randomUUID();
		when(service.resume("visitor-token", sessionId, "1001-0", 10)).thenReturn(List.of(
			new RunEventResult("1002-0", "run-1", 1, "content.delta", "hello")));
		PublicChatController controller = new PublicChatController(service);

		assertThat(controller.stream(sessionId, "visitor-token", "1001-0", 10).collectList().block())
			.singleElement()
			.satisfies(event -> {
				assertThat(event.id()).isEqualTo("1002-0");
				assertThat(event.event()).isEqualTo("content.delta");
				assertThat(event.data()).isEqualTo("hello");
			});
	}
}
