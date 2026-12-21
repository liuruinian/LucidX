package com.lucidx.integration;

import com.lucidx.common.integration.autoconfigure.IntegrationAutoConfiguration;
import com.lucidx.integration.adapter.web.IntegrationController;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class IntegrationConfigurationTest {
	private final AutoConfigurations configuration = AutoConfigurations.of(IntegrationAutoConfiguration.class);

	@Test
	void absentAndDisabledDoNotRegisterEndpointsOrRequireDatabase() {
		WebApplicationContextRunner servlet = new WebApplicationContextRunner().withConfiguration(this.configuration);
		servlet.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(IntegrationController.class));
		servlet.withPropertyValues("lucidx.extensions.integration.enabled=false")
			.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(IntegrationController.class));
	}

	@Test
	void consoleApplicationsNeverLoadTheExtension() {
		new ApplicationContextRunner()
			.withConfiguration(this.configuration)
			.withPropertyValues("lucidx.extensions.integration.enabled=true")
			.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(IntegrationController.class));
	}
}
