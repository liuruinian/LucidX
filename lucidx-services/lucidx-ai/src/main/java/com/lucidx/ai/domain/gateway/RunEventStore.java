package com.lucidx.ai.domain.gateway;

import java.util.List;

import com.lucidx.ai.domain.run.RunEvent;

public interface RunEventStore {
	String append(RunEvent event);

	List<RunEvent> readAfter(String runId, String lastEventId, int limit);
}
