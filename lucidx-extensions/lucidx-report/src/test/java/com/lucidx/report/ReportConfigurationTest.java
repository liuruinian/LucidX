package com.lucidx.report;

import com.lucidx.common.report.autoconfigure.ReportAutoConfiguration;
import com.lucidx.report.adapter.web.ReportController;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class ReportConfigurationTest {
	private final AutoConfigurations configuration = AutoConfigurations.of(ReportAutoConfiguration.class);

	@Test
	void absentAndDisabledDoNotRegisterEndpointsOrRequireDatabase() {
		WebApplicationContextRunner servlet = new WebApplicationContextRunner().withConfiguration(this.configuration);
		servlet.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ReportController.class));
		servlet.withPropertyValues("lucidx.extensions.report.enabled=false")
			.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ReportController.class));
	}

	@Test
	void consoleApplicationsNeverLoadTheExtension() {
		new ApplicationContextRunner()
			.withConfiguration(this.configuration)
			.withPropertyValues("lucidx.extensions.report.enabled=true")
			.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ReportController.class));
	}
}
