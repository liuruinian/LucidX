package com.lucidx.integration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import com.lucidx.common.integration.autoconfigure.IntegrationAutoConfiguration;
import com.lucidx.integration.adapter.web.IntegrationController;

import static org.assertj.core.api.Assertions.assertThat;

class IntegrationConfigurationTest {
    private final AutoConfigurations configuration = AutoConfigurations.of(IntegrationAutoConfiguration.class);

    @Test
    void absentAndDisabledDoNotRegisterEndpointsOrRequireDatabase() {
        var servlet = new WebApplicationContextRunner().withConfiguration(configuration);
        servlet.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(IntegrationController.class));
        servlet.withPropertyValues("lucidx.extensions.integration.enabled=false")
            .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(IntegrationController.class));
    }

    @Test
    void consoleApplicationsNeverLoadTheExtension() {
        new ApplicationContextRunner()
            .withConfiguration(configuration)
            .withPropertyValues("lucidx.extensions.integration.enabled=true")
            .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(IntegrationController.class));
    }
}
