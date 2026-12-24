package com.lucidx.system.app.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.lucidx.common.audit.AuditActor;
import com.lucidx.common.audit.AuditActorProvider;
import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditEventSink;
import org.jspecify.annotations.Nullable;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
public class FileAuditFailureService {
	private final AuditEventSink sink;

	private final AuditActorProvider actors;

	private final Clock clock;

	public FileAuditFailureService(AuditEventSink sink, AuditActorProvider actors,
			ObjectProvider<Clock> clocks) {
		this.sink = sink;
		this.actors = actors;
		this.clock = clocks.getIfAvailable(Clock::systemUTC);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void upload(Throwable error) {
		append("system:file:upload", null, error);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void download(long id, Throwable error) {
		append("system:file:download", Long.toString(id), error);
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void preview(long id, Throwable error) {
		append("system:file:preview", Long.toString(id), error);
	}

	private void append(String operation, @Nullable String targetId, Throwable error) {
		AuditActor actor = this.actors.currentActor();
		String type = error.getClass().getSimpleName();
		AuditEvent event = new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.SYSTEM, actor.tenantId(),
				actor.kind(), actor.actorId(), actor.actingBy(), operation, "FILE", targetId,
				AuditEvent.Outcome.FAILURE, Instant.now(this.clock), AuditEvent.trace(actor.traceId()),
				Map.of("errorType", type.isEmpty() ? "Exception" : type, "durationMs", "0"));
		this.sink.append(event);
	}
}
