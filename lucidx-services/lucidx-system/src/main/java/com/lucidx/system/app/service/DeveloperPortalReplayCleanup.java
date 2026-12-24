package com.lucidx.system.app.service;

import java.util.concurrent.atomic.LongAdder;

import com.lucidx.system.domain.gateway.DeveloperPortalReplayGateway;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 定期清理过期的门户签名重放摘要，避免共享表无限增长。 */
@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = "lucidx.developer-portal.enabled", havingValue = "true")
public class DeveloperPortalReplayCleanup implements MeterBinder {

	private static final Logger log = LoggerFactory.getLogger(DeveloperPortalReplayCleanup.class);

	private final DeveloperPortalReplayGateway gateway;

	private final LongAdder purged = new LongAdder();

	private final LongAdder errors = new LongAdder();

	public DeveloperPortalReplayCleanup(DeveloperPortalReplayGateway gateway) {
		this.gateway = gateway;
	}

	@Override
	public void bindTo(MeterRegistry registry) {
		FunctionCounter.builder("lucidx.developer.portal.replay.purged", this.purged, LongAdder::sum)
			.register(registry);
		FunctionCounter.builder("lucidx.developer.portal.replay.cleanup.errors", this.errors, LongAdder::sum)
			.register(registry);
	}

	@Scheduled(fixedDelayString = "${lucidx.developer-portal.replay-cleanup-delay-ms:60000}")
	public void tick() {
		try {
			this.purged.add(this.gateway.purgeExpired());
		}
		catch (RuntimeException failure) {
			this.errors.increment();
			log.error("DEVELOPER_REPLAY_CLEANUP_FAILED errorType={}", failure.getClass().getSimpleName());
		}
	}
}
