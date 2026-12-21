package com.lucidx.common.audit.autoconfigure;

import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.audit.redis.AuditDelivery;
import com.lucidx.common.audit.redis.AuditRelay;
import com.lucidx.common.audit.redis.HttpAuditDelivery;
import com.lucidx.common.audit.redis.ReactiveAuditQueue;
import com.lucidx.common.audit.redis.SyncAuditPublisher;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import reactor.core.publisher.Mono;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.reactive.function.client.WebClient;

@AutoConfiguration(afterName = {
	"org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration",
	"org.springframework.boot.data.redis.autoconfigure.DataRedisReactiveAutoConfiguration"
})
@ConditionalOnClass({ReactiveStringRedisTemplate.class, WebClient.class})
@ConditionalOnProperty(prefix = "lucidx.audit", name = "enabled", matchIfMissing = true)
@Conditional(AuditRemoteSourceCondition.class)
@EnableConfigurationProperties(AuditProperties.class)
public class AuditTransportAutoConfiguration {
	@Bean
	@ConditionalOnMissingBean
	@ConditionalOnBean(StringRedisTemplate.class)
	@ConditionalOnProperty(prefix = "lucidx.audit", name = "source", havingValue = "AUTH")
	public SyncAuditPublisher lxSyncAuditPublisher(StringRedisTemplate redis, AuditProperties properties) {
		return new SyncAuditPublisher(redis, properties);
	}

	@Bean
	@ConditionalOnMissingBean
	@ConditionalOnBean(ReactiveStringRedisTemplate.class)
	public ReactiveAuditQueue lxReactiveAuditQueue(ReactiveStringRedisTemplate redis, AuditProperties properties) {
		return new ReactiveAuditQueue(redis, properties);
	}

	@Bean
	@ConditionalOnMissingBean
	public AuditDelivery lxAuditDelivery(
		@Qualifier("lxAuditWebClient") ObjectProvider<WebClient> dedicated,
		ObjectProvider<WebClient.Builder> builders,
		AuditProperties properties
	) {
		WebClient client = dedicated.getIfAvailable();
		WebClient.Builder builder = client == null ? builders.getIfUnique(WebClient::builder) : client.mutate();
		return new HttpAuditDelivery(builder, properties);
	}

	@Bean
	@ConditionalOnMissingBean
	@ConditionalOnBean({ReactiveAuditQueue.class, AuditDelivery.class})
	public AuditRelay lxAuditRelay(ReactiveAuditQueue queue, AuditDelivery delivery) {
		return new AuditRelay(queue, delivery);
	}

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnWebApplication
	@ConditionalOnProperty(prefix = "lucidx.audit.delivery", name = "enabled", matchIfMissing = true)
	@EnableScheduling
	static class Jobs {
	}

	@Bean
	@ConditionalOnMissingBean
	@ConditionalOnBean(AuditRelay.class)
	@ConditionalOnWebApplication
	@ConditionalOnProperty(prefix = "lucidx.audit.delivery", name = "enabled", matchIfMissing = true)
	Task auditDeliveryTask(AuditRelay relay) {
		return new Task(relay);
	}

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnClass(MeterRegistry.class)
	static class Metrics {
		@Bean
		@ConditionalOnMissingBean(name = "lxAuditMetrics")
		SmartInitializingSingleton lxAuditMetrics(
			ObjectProvider<MeterRegistry> meters,
			ObjectProvider<AuditRelay> relays,
			AuditProperties properties
		) {
			return () -> {
				MeterRegistry registry = meters.getIfAvailable();
				AuditRelay relay = relays.getIfAvailable();
				if (registry == null || relay == null) {
					return;
				}
				String source = properties.getSource().name();
				Gauge.builder("lucidx.audit.pending", relay, AuditRelay::pending)
					.tag("source", source)
					.register(registry);
				Gauge.builder("lucidx.audit.dead", relay, AuditRelay::dead)
					.tag("source", source)
					.register(registry);
				FunctionCounter.builder("lucidx.audit.confirmed", relay, AuditRelay::confirmedCount)
					.tag("source", source)
					.register(registry);
				FunctionCounter.builder("lucidx.audit.errors", relay, AuditRelay::errorCount)
					.tag("source", source)
					.register(registry);
			};
		}
	}

	public static class Task {
		private final AuditRelay relay;

		public Task(AuditRelay relay) {
			this.relay = relay;
		}

		@Scheduled(fixedDelayString = "${lucidx.audit.delivery.delay-ms:3000}")
		public Mono<Integer> deliver() {
			return Mono.defer(this.relay::drain);
		}
	}
}
