package com.lucidx.system.config;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyPropertiesTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(Binding.class);

	@Test
	void bindAcceptsDefaultsAndRejectsInvalidSettings() {
		this.runner.run(context -> assertThat(context).hasSingleBean(ApiKeyProperties.class));
		this.runner.withPropertyValues(
			"lucidx.apikey.reconcile-initial-delay-ms=0",
			"lucidx.apikey.reconcile-batch-size=1000"
		).run(context -> assertThat(context).hasSingleBean(ApiKeyProperties.class));
		for (String invalid : List.of(
			"lucidx.apikey.reconcile-interval-ms=0",
			"lucidx.apikey.reconcile-batch-size=1001",
			"lucidx.apikey.reconcile-initial-delay-ms=-1",
			"lucidx.apikey.reconcile-batch-size=0"
		)) {
			this.runner.withPropertyValues(invalid).run(context -> assertThat(context).hasFailed());
		}
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(ApiKeyProperties.class)
	static class Binding {
	}
}
