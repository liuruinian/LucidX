package com.lucidx.common.resilience.autoconfigure;

import java.util.List;

import com.lucidx.common.resilience.BoundedWebClients;
import com.lucidx.common.resilience.HttpResilienceProperties;
import com.lucidx.common.resilience.Target;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import reactor.netty.http.client.HttpClient;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@AutoConfiguration
@ConditionalOnClass({WebClient.class, HttpClient.class, Bulkhead.class, CircuitBreaker.class})
@ConditionalOnWebApplication
@ConditionalOnProperty(prefix = "lucidx.http", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(HttpResilienceProperties.class)
public class HttpResilienceAutoConfiguration {
	@Bean
	@ConditionalOnMissingBean
	public BoundedWebClients lxBoundedWebClients(HttpResilienceProperties properties) {
		return new BoundedWebClients(properties);
	}

	@Configuration(proxyBeanMethods = false)
	@ConditionalOnClass(MeterRegistry.class)
	static class Metrics {
		@Bean
		@ConditionalOnMissingBean(name = "lxHttpMetrics")
		SmartInitializingSingleton lxHttpMetrics(ObjectProvider<MeterRegistry> meters, BoundedWebClients clients) {
			return () -> meters.ifAvailable(registry -> {
				for (Target target : Target.values()) {
					List<Tag> tags = List.of(Tag.of("target", target.name()));
					registry.gauge("lucidx.http.permits", tags, clients, current -> current.available(target));
					registry.gauge("lucidx.http.circuit.open", tags, clients,
						current -> current.state(target) == CircuitBreaker.State.OPEN ? 1 : 0);
				}
			});
		}
	}

	@Bean
	@ConditionalOnMissingBean(name = "lxAuditWebClient")
	@ConditionalOnProperty("lucidx.audit.source")
	public WebClient lxAuditWebClient(BoundedWebClients clients) {
		return clients.build(Target.AUDIT, WebClient.builder());
	}
}
