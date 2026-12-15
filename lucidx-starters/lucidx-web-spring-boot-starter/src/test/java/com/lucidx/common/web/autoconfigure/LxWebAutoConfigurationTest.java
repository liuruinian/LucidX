package com.lucidx.common.web.autoconfigure;

import com.lucidx.common.web.exception.GlobalExceptionHandler;
import com.lucidx.common.web.filter.TraceIdFilter;
import com.lucidx.common.web.filter.XssFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("web starter 自动装配四件套")
class LxWebAutoConfigurationTest {

    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LxWebAutoConfiguration.class));

    @Test
    @DisplayName("有 web 环境且未关闭时装配全部 Bean")
    void shouldAssembleAllBeansByDefault() {
        webRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(TraceIdFilter.class);
            assertThat(context).hasSingleBean(XssFilter.class);
            assertThat(context).hasSingleBean(GlobalExceptionHandler.class);
            assertThat(context).hasSingleBean(Jackson2ObjectMapperBuilderCustomizer.class);
        });
    }

    @Test
    @DisplayName("缺少 web 环境时不装配（条件守门生效）")
    void shouldNotAssembleWithoutServletWebContext() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LxWebAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TraceIdFilter.class);
                    assertThat(context).doesNotHaveBean(GlobalExceptionHandler.class);
                });
    }

    @Test
    @DisplayName("enabled=false 时整体不装配")
    void shouldNotAssembleWhenDisabled() {
        webRunner.withPropertyValues("lucidx.web.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TraceIdFilter.class);
                    assertThat(context).doesNotHaveBean(XssFilter.class);
                    assertThat(context).doesNotHaveBean(GlobalExceptionHandler.class);
                });
    }

    @Test
    @DisplayName("单项开关可独立关闭")
    void shouldSupportPartialSwitches() {
        webRunner.withPropertyValues("lucidx.web.trace.enabled=false", "lucidx.web.xss.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(TraceIdFilter.class);
                    assertThat(context).doesNotHaveBean(XssFilter.class);
                    // 关掉两个过滤器不应连带关掉异常处理
                    assertThat(context).hasSingleBean(GlobalExceptionHandler.class);
                });
    }

    @Test
    @DisplayName("业务自定义 Bean 可覆盖默认实现")
    void shouldBackOffWhenUserProvidesBean() {
        webRunner.withUserConfiguration(CustomHandlerConfiguration.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(GlobalExceptionHandler.class);
                    assertThat(context.getBean(GlobalExceptionHandler.class))
                            .isInstanceOf(CustomGlobalExceptionHandler.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomHandlerConfiguration {

        @Bean
        GlobalExceptionHandler customGlobalExceptionHandler() {
            return new CustomGlobalExceptionHandler();
        }
    }

    static class CustomGlobalExceptionHandler extends GlobalExceptionHandler {
    }
}
