package com.lucidx.system.app.service;

import com.lucidx.system.domain.gateway.AuditGateway;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuditBackgroundTasksTest {
	private final AuditService service = mock(AuditService.class);

	private final AuditBackgroundTasks.Collector collector = new AuditBackgroundTasks.Collector(this.service);

	@Test
	void archiveBackfillShouldDrainAtMostThreeBatchesAndExposeMetrics() {
		AuditArchiveService archives = mock(AuditArchiveService.class);
		when(archives.archivePending(200)).thenReturn(200, 200, 200, 1)
			.thenThrow(AssertionError.class);
		AuditBackgroundTasks.ArchiveBackfiller backfiller = new AuditBackgroundTasks.ArchiveBackfiller(archives);
		SimpleMeterRegistry metrics = new SimpleMeterRegistry();
		try {
			backfiller.bindTo(metrics);

			backfiller.tick();

			assertThat(metrics.get("lucidx.audit.archive.backfill.confirmed").functionCounter().count())
				.isEqualTo(600);
			assertThat(metrics.get("lucidx.audit.archive.backfill.errors").functionCounter().count())
				.isZero();
		}
		finally {
			metrics.close();
		}
	}

	@Test
	void tickWhenSaturatedDrainsAtMostThreeBatchesThenYields() {
		when(this.service.collect()).thenReturn(50, 50, 50, 17)
			.thenThrow(AssertionError.class);
		when(this.service.backlog()).thenReturn(new AuditGateway.Backlog(17, 2), new AuditGateway.Backlog(0, 2));
		SimpleMeterRegistry metrics = new SimpleMeterRegistry();
		try {
			this.collector.bindTo(metrics);

			this.collector.tick();
			assertThat(metrics.get("lucidx.audit.confirmed").functionCounter().count()).isEqualTo(150);
			assertThat(metrics.get("lucidx.audit.pending").gauge().value()).isEqualTo(17);
			assertThat(metrics.get("lucidx.audit.dead").gauge().value()).isEqualTo(2);

			this.collector.tick();
			assertThat(metrics.get("lucidx.audit.confirmed").functionCounter().count()).isEqualTo(167);
			assertThat(metrics.get("lucidx.audit.pending").gauge().value()).isZero();
			assertThat(metrics.get("lucidx.audit.errors").functionCounter().count()).isZero();
		}
		finally {
			metrics.close();
		}
	}

	@Test
	void tickWhenSecondBatchFailsKeepsConfirmedCountAndRefreshesBacklogOnRecovery() {
		when(this.service.collect()).thenReturn(50)
			.thenThrow(IllegalStateException.class)
			.thenReturn(8);
		when(this.service.backlog()).thenReturn(new AuditGateway.Backlog(0, 0));
		SimpleMeterRegistry metrics = new SimpleMeterRegistry();
		try {
			this.collector.bindTo(metrics);

			this.collector.tick();
			assertThat(metrics.get("lucidx.audit.confirmed").functionCounter().count()).isEqualTo(50);
			assertThat(metrics.get("lucidx.audit.errors").functionCounter().count()).isOne();
			assertThat(metrics.get("lucidx.audit.pending").gauge().value()).isNaN();

			this.collector.tick();
			assertThat(metrics.get("lucidx.audit.confirmed").functionCounter().count()).isEqualTo(58);
			assertThat(metrics.get("lucidx.audit.pending").gauge().value()).isZero();
		}
		finally {
			metrics.close();
		}
	}
}
