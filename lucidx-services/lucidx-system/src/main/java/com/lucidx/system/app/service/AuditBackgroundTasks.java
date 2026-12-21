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
}
