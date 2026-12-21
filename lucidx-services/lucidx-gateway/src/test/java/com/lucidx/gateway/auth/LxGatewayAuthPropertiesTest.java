package com.lucidx.gateway.auth;

import java.util.List;

import org.junit.jupiter.api.Test;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class LxGatewayAuthPropertiesTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(Binding.class);

	@Test
	void bindAcceptsDefaultsAndRejectsInvalidSettings() {
		this.runner.run(context -> assertThat(context).hasSingleBean(LxGatewayAuthProperties.class));
		this.runner.withPropertyValues(
			"lucidx.gateway-auth.jwt-cache-seconds=0",
			"lucidx.gateway-auth.public-paths[0]=/oauth2/**"
		).run(context -> assertThat(context).hasSingleBean(LxGatewayAuthProperties.class));
		for (String invalid : List.of(
			"lucidx.gateway-auth.jwt-cache-seconds=-1",
			"lucidx.gateway-auth.public-paths[0]=/**",
			"lucidx.gateway-auth.public-paths[0]=relative",
			"lucidx.gateway-auth.issuer="
		)) {
			this.runner.withPropertyValues(invalid).run(context -> assertThat(context).hasFailed());
		}
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(LxGatewayAuthProperties.class)
	static class Binding {
	}
}
