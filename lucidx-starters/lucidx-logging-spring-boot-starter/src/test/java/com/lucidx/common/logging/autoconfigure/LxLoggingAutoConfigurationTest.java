package com.lucidx.common.logging.autoconfigure;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.zalando.logbook.Logbook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("logging starter 自动装配四件套")
class LxLoggingAutoConfigurationTest {

    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LxLoggingAutoConfiguration.class));

    @Test
    @DisplayName("有 servlet 环境时装配 Logbook 与 order=-80 的过滤器")
    void shouldAssembleLogbookAndFilter() {
        webRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(Logbook.class);

            FilterRegistrationBean<?> registration =
                    context.getBean("lxLogbookFilter", FilterRegistrationBean.class);
            assertThat(registration.getOrder())
                    .as("必须在租户上下文（-90）之后、业务之前")
                    .isEqualTo(LxLoggingAutoConfiguration.LOGBOOK_FILTER_ORDER);
        });
    }

    @Test
    @DisplayName("非 web 环境只装配 Logbook，不注册过滤器")
    void shouldOnlyAssembleLogbookWithoutWeb() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LxLoggingAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(Logbook.class);
                    assertThat(context).doesNotHaveBean("lxLogbookFilter");
                });
    }

    @Test
    @DisplayName("enabled=false 时整体不装配")
    void shouldNotAssembleWhenDisabled() {
        webRunner.withPropertyValues("lucidx.logging.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(Logbook.class);
                    assertThat(context).doesNotHaveBean("lxLogbookFilter");
                });
    }

    @Test
    @DisplayName("logbook.enabled=false 时只关出入参日志")
    void shouldAllowDisablingLogbookOnly() {
        webRunner.withPropertyValues("lucidx.logging.logbook.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(Logbook.class);
                    assertThat(context).doesNotHaveBean("lxLogbookFilter");
                });
    }

    @Test
    @DisplayName("业务自定义 Logbook 可覆盖默认实现")
    void shouldBackOffWhenUserProvidesLogbook() {
        Logbook custom = mock(Logbook.class);

        webRunner.withBean(Logbook.class, () -> custom)
                .run(context -> assertThat(context.getBean(Logbook.class)).isSameAs(custom));
    }
}
