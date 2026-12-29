package com.lucidx.ai.adapter.publicapi;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.PublicChatService;
import com.lucidx.ai.app.service.PublicSendResult;
import com.lucidx.ai.app.service.PublicVisitorResult;
import com.lucidx.ai.app.service.RunEventResult;
import com.lucidx.common.core.R;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/ai-public/chat")
public class PublicChatController {
	private final PublicChatService chat;

	public PublicChatController(PublicChatService chat) { this.chat = chat; }

	@PostMapping("/visitor")
	public R<PublicVisitorResult> visitor(@Valid @RequestBody VisitorRequest request) {
		return R.ok(this.chat.registerVisitor(request.agentUuid()));
	}

	@PostMapping("/send")
	public R<PublicSendResult> send(@Valid @RequestBody SendRequest request,
		@RequestHeader("Idempotency-Key") String idempotencyKey) {
		return R.ok(this.chat.send(request.agentUuid(), request.token(), request.sessionId(), request.content(),
			idempotencyKey));
	}

	@GetMapping("/resume")
	public R<List<RunEventResult>> resume(@RequestParam UUID sessionId, @RequestParam String token,
		@RequestHeader(value = "Last-Event-ID", required = false) String lastEventId,
		@RequestParam(defaultValue = "1000") int limit) {
		return R.ok(this.chat.resume(token, sessionId, lastEventId, limit));
	}

	@GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public Flux<ServerSentEvent<String>> stream(@RequestParam UUID sessionId, @RequestParam String token,
		@RequestHeader(value = "Last-Event-ID", required = false) String lastEventId,
		@RequestParam(defaultValue = "1000") int limit) {
		return Flux.fromIterable(this.chat.resume(token, sessionId, lastEventId, limit))
			.map(event -> ServerSentEvent.<String>builder(event.data())
				.id(event.eventId()).event(event.eventType()).build());
	}

	@PostMapping("/stop")
	public R<Void> stop(@Valid @RequestBody StopRequest request) {
		this.chat.stop(request.token(), request.sessionId());
		return R.ok();
	}

	public record VisitorRequest(@NotNull UUID agentUuid) { }
	public record SendRequest(@NotNull UUID agentUuid, @NotBlank String token, UUID sessionId,
		@NotBlank @Size(max = 32_000) String content) { }
	public record StopRequest(@NotBlank String token, @NotNull UUID sessionId) { }
}
