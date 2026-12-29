package com.lucidx.common.resilience;

import java.util.Collection;

import com.lucidx.common.resilience.autoconfigure.HttpResilienceAutoConfiguration;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class HttpResilienceAutoConfigurationTest {
	private final AutoConfigurations configuration = AutoConfigurations.of(HttpResilienceAutoConfiguration.class);

	private final ReactiveWebApplicationContextRunner web = new ReactiveWebApplicationContextRunner()
		.withConfiguration(this.configuration);

	@Test
	void defaultsToBoundedPoolsOnlyInsideWebApplications() {
		this.web.run(context -> {
			assertThat(context).hasSingleBean(BoundedWebClients.class);
			assertThat(context).doesNotHaveBean("lxAuditWebClient");
			HttpResilienceProperties properties = context.getBean(HttpResilienceProperties.class);
			assertThat(properties.connectTimeoutMs()).isEqualTo(3000);
			assertThat(properties.maxConnections()).isEqualTo(64);
			assertThat(properties.totalTimeout(Target.AUTH).toMillis()).isEqualTo(15_000);
			assertThat(properties.totalTimeout(Target.GATEWAY).toMillis()).isEqualTo(120_000);
			assertThat(properties.maxPending()).isEqualTo(32);
		});

		new ApplicationContextRunner()
			.withConfiguration(this.configuration)
			.run(context -> assertThat(context).doesNotHaveBean(BoundedWebClients.class));
	}

	@Test
	void externalCapabilitiesRemainOptionalAndTheStarterCanBeDisabled() {
		this.web.withClassLoader(new FilteredClassLoader("reactor.netty"))
			.run(context -> assertThat(context).doesNotHaveBean(BoundedWebClients.class));
		this.web.withClassLoader(new FilteredClassLoader("io.github.resilience4j"))
			.run(context -> assertThat(context).doesNotHaveBean(BoundedWebClients.class));
		this.web.withPropertyValues("lucidx.http.enabled=false")
			.run(context -> assertThat(context).doesNotHaveBean(BoundedWebClients.class));
	}

	@Test
	void fixedTargetNamesAreTheOnlyClientMetricDimensions() {
		this.web.withBean(io.micrometer.core.instrument.simple.SimpleMeterRegistry.class,
			io.micrometer.core.instrument.simple.SimpleMeterRegistry::new)
			.run(context -> {
				MeterRegistry metrics = context.getBean(io.micrometer.core.instrument.MeterRegistry.class);
				Collection<Gauge> permits = metrics.get("lucidx.http.permits").gauges();

				assertThat(permits).hasSize(5);
				for (Gauge permit : permits) {
					assertThat(permit.getId().getTags()).hasSize(1);
					assertThat(permit.getId().getTag("target")).isIn("AUTH", "JWKS", "GATEWAY", "AI_GATEWAY", "AUDIT");
				}
			});
	}

	@Test
	void respectsApplicationOwnedClients() {
		BoundedWebClients custom = mock(BoundedWebClients.class);
		this.web.withBean(BoundedWebClients.class, () -> custom)
			.run(context -> assertThat(context.getBean(BoundedWebClients.class)).isSameAs(custom));
	}

	@Test
	void rejectsInvalidBudgetsAndProvidesAnIsolatedClientForAudit() {
		for (String option : new String[]{"max-pending=-1", "max-connections=0", "response-timeout-ms=0",
			"total-timeout-ms=0", "stream-total-timeout-ms=99999999",
			"failure-rate=101", "minimum-calls=1000", "open-seconds=0"}) {
			this.web.withPropertyValues("lucidx.http." + option)
				.run(context -> assertThat(context).hasFailed());
		}

		this.web.withPropertyValues("lucidx.audit.source=AUTH", "lucidx.http.max-concurrent=3")
			.run(context -> {
				assertThat(context).hasBean("lxAuditWebClient");
				BoundedWebClients clients = context.getBean(BoundedWebClients.class);
				assertThat(clients.available(Target.AUDIT)).isEqualTo(3);
			});
	}
}
