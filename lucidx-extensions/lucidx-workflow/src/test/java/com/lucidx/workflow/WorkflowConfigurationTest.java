package com.lucidx.workflow;

import com.lucidx.common.workflow.autoconfigure.WorkflowAutoConfiguration;
import com.lucidx.workflow.adapter.web.WorkflowController;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowConfigurationTest {
	private final AutoConfigurations configuration = AutoConfigurations.of(WorkflowAutoConfiguration.class);

	@Test
	void absentAndDisabledDoNotRegisterEndpointsOrRequireDatabase() {
		WebApplicationContextRunner servlet = new WebApplicationContextRunner().withConfiguration(this.configuration);
		servlet.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(WorkflowController.class));
		servlet.withPropertyValues("lucidx.extensions.workflow.enabled=false")
			.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(WorkflowController.class));
	}

	@Test
	void consoleApplicationsNeverLoadTheExtension() {
		new ApplicationContextRunner()
			.withConfiguration(this.configuration)
			.withPropertyValues("lucidx.extensions.workflow.enabled=true")
			.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(WorkflowController.class));
	}
}
