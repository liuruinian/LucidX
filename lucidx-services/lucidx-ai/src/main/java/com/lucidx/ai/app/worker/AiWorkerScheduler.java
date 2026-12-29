package com.lucidx.ai.app.worker;

import com.lucidx.ai.config.AiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Relays outbox rows and drains the Redis Stream with bounded work per pass. */
@Component
@ConditionalOnProperty(prefix = "lucidx.ai.worker", name = "enabled", havingValue = "true")
public class AiWorkerScheduler {
	private static final Logger log = LoggerFactory.getLogger(AiWorkerScheduler.class);

	private final RunOutboxRelay relay;
	private final AiRunWorker worker;
	private final AiProperties properties;

	public AiWorkerScheduler(RunOutboxRelay relay, AiRunWorker worker, AiProperties properties) {
		this.relay = relay;
		this.worker = worker;
		this.properties = properties;
	}

	@Scheduled(fixedDelayString = "${lucidx.ai.worker.poll-ms:500}")
	public void runOnce() {
		AiProperties.Worker settings = this.properties.getWorker();
		try {
			this.relay.relay(settings.getBatchSize());
			this.worker.recoverStale(settings.getGroup(), settings.getConsumer(), settings.getStaleAfterMs(),
				settings.getBatchSize());
			this.worker.processOnce(settings.getGroup(), settings.getConsumer(), settings.getBatchSize());
		}
		catch (RuntimeException failure) {
			log.warn("AI worker pass failed group={} consumer={}", settings.getGroup(), settings.getConsumer(), failure);
		}
	}
}
