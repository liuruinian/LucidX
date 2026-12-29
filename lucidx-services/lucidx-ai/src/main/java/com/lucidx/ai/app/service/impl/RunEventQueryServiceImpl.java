package com.lucidx.ai.app.service.impl;

import java.util.List;

import com.lucidx.ai.app.service.RunEventQueryService;
import com.lucidx.ai.app.service.RunEventResult;
import com.lucidx.ai.domain.gateway.RunEventStore;
import org.springframework.stereotype.Service;

@Service
public class RunEventQueryServiceImpl implements RunEventQueryService {
	private final RunEventStore eventStore;

	public RunEventQueryServiceImpl(RunEventStore eventStore) {
		this.eventStore = eventStore;
	}

	@Override
	public List<RunEventResult> readAfter(String runId, String lastEventId, int limit) {
		return this.eventStore.readAfter(runId, lastEventId, limit).stream()
			.map(event -> new RunEventResult(event.eventId(), event.runId(), event.sequence(), event.eventType(),
				event.data()))
			.toList();
	}
}
