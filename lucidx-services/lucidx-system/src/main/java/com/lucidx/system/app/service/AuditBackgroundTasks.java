package com.lucidx.system.app.service;

import java.util.concurrent.atomic.LongAdder;

import com.lucidx.system.domain.gateway.AuditGateway;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 只在真实 Servlet 服务启动后台任务，隔离持久化测试手动执行以验证恢复和失败。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableScheduling
public class AuditBackgroundTasks {
	@Bean
	@ConditionalOnProperty(prefix = "lucidx.audit.collector", name = "enabled", matchIfMissing = true)
	public Collector auditCollector(AuditService service) {
		return new Collector(service);
	}

	@Bean
	@ConditionalOnProperty(prefix = "lucidx.audit.retention", name = "cleanup-enabled", havingValue = "true")
	public Cleanup auditCleanup(AuditService service) {
		return new Cleanup(service);
	}

	@Bean
	@ConditionalOnProperty(prefix = "lucidx.audit.archive", name = "verify-enabled", matchIfMissing = true)
	public ArchiveVerifier auditArchiveVerifier(AuditArchiveService service) {
		return new ArchiveVerifier(service);
	}

	@Bean
	@ConditionalOnProperty(prefix = "lucidx.audit.archive", name = "backfill-enabled", matchIfMissing = true)
	public ArchiveBackfiller auditArchiveBackfiller(AuditArchiveService service) {
		return new ArchiveBackfiller(service);
	}

	public static class Collector implements MeterBinder {
		private static final Logger log = LoggerFactory.getLogger(Collector.class);

		private static final int MAX_BATCHES_PER_TICK = 3;

		private final AuditService service;

		private final LongAdder errors = new LongAdder();

		private final LongAdder confirmed = new LongAdder();

		private volatile AuditGateway.@Nullable Backlog depth;

		public Collector(AuditService service) {
			this.service = service;
		}

		@Override
		public void bindTo(MeterRegistry registry) {
			Gauge.builder("lucidx.audit.pending", this, Collector::pending)
				.tag("source", "SYSTEM")
				.register(registry);
			Gauge.builder("lucidx.audit.dead", this, Collector::dead)
				.tag("source", "SYSTEM")
				.register(registry);
			FunctionCounter.builder("lucidx.audit.confirmed", this.confirmed, LongAdder::sum)
				.tag("source", "SYSTEM")
				.register(registry);
			FunctionCounter.builder("lucidx.audit.errors", this.errors, LongAdder::sum)
				.tag("source", "SYSTEM")
				.register(registry);
		}

		private double pending() {
			AuditGateway.Backlog current = this.depth;
			return current == null ? Double.NaN : current.pending();
		}

		private double dead() {
			AuditGateway.Backlog current = this.depth;
			return current == null ? Double.NaN : current.dead();
		}

		@Scheduled(fixedDelayString = "${lucidx.audit.collector.delay-ms:3000}")
		public void tick() {
			try {
				// 仅在满批时追赶积压。每次通过网关代理另开事务，有界让出调度器。
				for (int batch = 0; batch < MAX_BATCHES_PER_TICK; batch++) {
					int count = this.service.collect();
					this.confirmed.add(count);
					if (count < AuditService.LOCAL_BATCH_SIZE) {
						break;
					}
				}
				this.depth = this.service.backlog();
			}
			catch (RuntimeException error) {
				this.depth = null;
				this.errors.increment();
				log.error("AUDIT_COLLECT_FAILED errorType={}", error.getClass().getSimpleName());
			}
		}
	}

	public static class Cleanup {
		private final AuditService service;

		public Cleanup(AuditService service) {
			this.service = service;
		}

		@Scheduled(fixedDelayString = "${lucidx.audit.retention.cleanup-delay-ms:86400000}")
		public void tick() {
			this.service.purgeExpired();
		}
	}

	public static class ArchiveVerifier implements MeterBinder {
		private static final Logger log = LoggerFactory.getLogger(ArchiveVerifier.class);

		private final AuditArchiveService service;

		private final LongAdder errors = new LongAdder();

		private final LongAdder invalidChains = new LongAdder();

		public ArchiveVerifier(AuditArchiveService service) {
			this.service = service;
		}

		@Override
		public void bindTo(MeterRegistry registry) {
			FunctionCounter.builder("lucidx.audit.archive.verify.errors", this.errors, LongAdder::sum)
				.register(registry);
			FunctionCounter.builder("lucidx.audit.archive.verify.invalid", this.invalidChains, LongAdder::sum)
				.register(registry);
		}

		@Scheduled(fixedDelayString = "${lucidx.audit.archive.verify-delay-ms:86400000}")
		public void tick() {
			try {
				int invalid = this.service.verifyLatest(100);
				this.invalidChains.add(invalid);
				if (invalid > 0) {
					log.error("AUDIT_ARCHIVE_VERIFY_FAILED invalidChains={}", invalid);
				}
			}
			catch (RuntimeException error) {
				this.errors.increment();
				log.error("AUDIT_ARCHIVE_VERIFY_ERROR errorType={}", error.getClass().getSimpleName());
			}
		}
	}

	public static class ArchiveBackfiller implements MeterBinder {
		private static final Logger log = LoggerFactory.getLogger(ArchiveBackfiller.class);

		private static final int MAX_BATCHES_PER_TICK = 3;

		private final AuditArchiveService service;

		private final LongAdder errors = new LongAdder();

		private final LongAdder confirmed = new LongAdder();

		public ArchiveBackfiller(AuditArchiveService service) {
			this.service = service;
		}

		@Override
		public void bindTo(MeterRegistry registry) {
			FunctionCounter.builder("lucidx.audit.archive.backfill.confirmed", this.confirmed, LongAdder::sum)
				.register(registry);
			FunctionCounter.builder("lucidx.audit.archive.backfill.errors", this.errors, LongAdder::sum)
				.register(registry);
		}

		@Scheduled(fixedDelayString = "${lucidx.audit.archive.backfill-delay-ms:30000}")
		public void tick() {
			try {
				for (int batch = 0; batch < MAX_BATCHES_PER_TICK; batch++) {
					int count = this.service.archivePending(200);
					this.confirmed.add(count);
					if (count < 200) {
						break;
					}
				}
			}
			catch (RuntimeException error) {
				this.errors.increment();
				log.error("AUDIT_ARCHIVE_BACKFILL_ERROR errorType={}", error.getClass().getSimpleName());
			}
		}
	}
}
