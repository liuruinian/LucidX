package com.lucidx.ai.domain.gateway;

import java.util.List;

import com.lucidx.ai.domain.run.RunTask;

public interface RunTaskQueue {
	String enqueue(String runId, String payload);

	List<RunTask> claim(String group, String consumer, int count);

	List<RunTask> claimStale(String group, String consumer, long minIdleMs, int count);

	void acknowledge(String group, String taskId);
}
