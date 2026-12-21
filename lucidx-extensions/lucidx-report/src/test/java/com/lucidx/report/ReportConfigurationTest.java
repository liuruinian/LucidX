package com.lucidx.report;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import com.lucidx.common.report.autoconfigure.ReportAutoConfiguration;
import com.lucidx.report.adapter.web.ReportController;

import static org.assertj.core.api.Assertions.assertThat;

class ReportConfigurationTest {
    private final AutoConfigurations configuration = AutoConfigurations.of(ReportAutoConfiguration.class);

    @Test
    void absentAndDisabledDoNotRegisterEndpointsOrRequireDatabase() {
        var servlet = new WebApplicationContextRunner().withConfiguration(configuration);
        servlet.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ReportController.class));
        servlet.withPropertyValues("lucidx.extensions.report.enabled=false")
            .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ReportController.class));
    }

    @Test
    void consoleApplicationsNeverLoadTheExtension() {
        new ApplicationContextRunner()
            .withConfiguration(configuration)
            .withPropertyValues("lucidx.extensions.report.enabled=true")
            .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ReportController.class));
    }
}
