package com.lucidx.workflow;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import com.lucidx.common.workflow.autoconfigure.WorkflowAutoConfiguration;
import com.lucidx.workflow.adapter.web.WorkflowController;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowConfigurationTest {
    private final AutoConfigurations configuration = AutoConfigurations.of(WorkflowAutoConfiguration.class);

    @Test
    void absentAndDisabledDoNotRegisterEndpointsOrRequireDatabase() {
        var servlet = new WebApplicationContextRunner().withConfiguration(configuration);
        servlet.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(WorkflowController.class));
        servlet.withPropertyValues("lucidx.extensions.workflow.enabled=false")
            .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(WorkflowController.class));
    }

    @Test
    void consoleApplicationsNeverLoadTheExtension() {
        new ApplicationContextRunner()
            .withConfiguration(configuration)
            .withPropertyValues("lucidx.extensions.workflow.enabled=true")
            .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(WorkflowController.class));
    }
}
