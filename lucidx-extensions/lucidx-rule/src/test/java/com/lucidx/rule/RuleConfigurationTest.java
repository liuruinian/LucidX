package com.lucidx.rule;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import com.lucidx.common.rule.autoconfigure.RuleAutoConfiguration;
import com.lucidx.rule.adapter.web.RuleController;

import static org.assertj.core.api.Assertions.assertThat;

class RuleConfigurationTest {
    private final AutoConfigurations configuration = AutoConfigurations.of(RuleAutoConfiguration.class);

    @Test
    void absentAndDisabledDoNotRegisterEndpointsOrRequireDatabase() {
        var servlet = new WebApplicationContextRunner().withConfiguration(configuration);
        servlet.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(RuleController.class));
        servlet.withPropertyValues("lucidx.extensions.rule.enabled=false")
            .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(RuleController.class));
    }

    @Test
    void consoleApplicationsNeverLoadTheExtension() {
        new ApplicationContextRunner()
            .withConfiguration(configuration)
            .withPropertyValues("lucidx.extensions.rule.enabled=true")
            .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(RuleController.class));
    }
}
