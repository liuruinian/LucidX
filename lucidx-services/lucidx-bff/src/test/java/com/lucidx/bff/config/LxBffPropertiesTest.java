package com.lucidx.bff.config;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class LxBffPropertiesTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(Binding.class);

	@Test
	void bindAcceptsDefaultsAndRejectsInvalidSettings() {
		this.runner.run(context -> assertThat(context).hasSingleBean(LxBffProperties.class));
		this.runner.withPropertyValues(
			"lucidx.bff.idle-timeout=5m",
			"lucidx.bff.absolute-timeout=1h"
		).run(context -> assertThat(context).hasSingleBean(LxBffProperties.class));
		for (String invalid : List.of(
			"lucidx.bff.idle-timeout=0s",
			"lucidx.bff.absolute-timeout=20m",
			"lucidx.bff.renewal-interval=0s",
			"lucidx.bff.rate-limit.ip-window=-1s",
			"lucidx.bff.rate-limit.account-max-attempts=0",
			"lucidx.bff.session-cookie-name=bad cookie"
		)) {
			this.runner.withPropertyValues(invalid).run(context -> assertThat(context).hasFailed());
		}
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(LxBffProperties.class)
	static class Binding {
	}
}
