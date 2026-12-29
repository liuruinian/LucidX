package com.lucidx.ai.app.worker;

import com.lucidx.ai.config.AiProperties;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AiWorkerSchedulerTests {
	@Test
	void runOnceRelaysAndProcessesFreshAndStaleTasks() {
		RunOutboxRelay relay = mock(RunOutboxRelay.class);
		AiRunWorker worker = mock(AiRunWorker.class);
		AiProperties properties = new AiProperties();
		properties.getWorker().setGroup("ai-workers");
		properties.getWorker().setConsumer("worker-test");
		properties.getWorker().setBatchSize(10);
		properties.getWorker().setStaleAfterMs(5_000);
		AiWorkerScheduler scheduler = new AiWorkerScheduler(relay, worker, properties);

		scheduler.runOnce();

		verify(relay).relay(10);
		verify(worker).recoverStale("ai-workers", "worker-test", 5_000, 10);
		verify(worker).processOnce("ai-workers", "worker-test", 10);
	}
}
