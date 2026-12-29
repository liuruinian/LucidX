package com.lucidx.ai.app.service;

import java.util.List;

public interface RunEventQueryService {
	List<RunEventResult> readAfter(String runId, String lastEventId, int limit);
}
