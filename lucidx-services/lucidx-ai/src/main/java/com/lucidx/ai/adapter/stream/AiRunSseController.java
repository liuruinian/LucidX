package com.lucidx.ai.adapter.stream;

import java.util.List;

import com.lucidx.ai.app.service.RunEventQueryService;
import com.lucidx.ai.app.service.RunEventResult;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/ai/stream")
public class AiRunSseController {
	private final RunEventQueryService events;

	public AiRunSseController(RunEventQueryService events) {
		this.events = events;
	}

	@GetMapping(value = "/{runId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public Flux<ServerSentEvent<String>> resume(@PathVariable String runId,
		@RequestHeader(value = "Last-Event-ID", required = false) String lastEventId,
		@RequestParam(defaultValue = "1000") int limit) {
		List<RunEventResult> recovered = this.events.readAfter(runId, lastEventId, limit);
		return Flux.fromIterable(recovered).map(event -> ServerSentEvent.<String>builder(event.data())
			.id(event.eventId()).event(event.eventType()).build());
	}
}
