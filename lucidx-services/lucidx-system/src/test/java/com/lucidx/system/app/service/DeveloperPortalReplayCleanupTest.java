package com.lucidx.system.app.service;

import com.lucidx.system.domain.gateway.DeveloperPortalReplayGateway;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeveloperPortalReplayCleanupTest {

	@Test
	void tickShouldPurgeExpiredReplayKeysAndExposeMetrics() {
		DeveloperPortalReplayGateway gateway = mock(DeveloperPortalReplayGateway.class);
		when(gateway.purgeExpired()).thenReturn(7);
		DeveloperPortalReplayCleanup cleanup = new DeveloperPortalReplayCleanup(gateway);
		SimpleMeterRegistry metrics = new SimpleMeterRegistry();
		try {
			cleanup.bindTo(metrics);

			cleanup.tick();

			assertThat(metrics.get("lucidx.developer.portal.replay.purged").functionCounter().count())
				.isEqualTo(7);
			assertThat(metrics.get("lucidx.developer.portal.replay.cleanup.errors").functionCounter().count())
				.isZero();
		}
		finally {
			metrics.close();
		}
	}
}
