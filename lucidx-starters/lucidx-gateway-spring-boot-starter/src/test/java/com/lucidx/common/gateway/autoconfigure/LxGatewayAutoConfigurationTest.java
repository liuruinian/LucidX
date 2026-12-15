package com.lucidx.common.gateway.autoconfigure;

import com.lucidx.common.gateway.filter.LxGrayFilter;
import com.lucidx.common.gateway.filter.LxHeaderSanitizeFilter;
import com.lucidx.common.gateway.ratelimit.LxTenantKeyResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.ssl.SslAutoConfiguration;
import org.springframework.boot.autoconfigure.web.reactive.WebFluxAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.cloud.gateway.config.GatewayAutoConfiguration;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("gateway starter 自动装配四件套")
class LxGatewayAutoConfigurationTest {

    private final ReactiveWebApplicationContextRunner reactiveRunner = new ReactiveWebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LxGatewayAutoConfiguration.class));

    @Test
    @DisplayName("reactive 环境装配租户限流 key、净化过滤器与灰度过滤器")
    void shouldAssembleBeansByDefault() {
        reactiveRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(LxHeaderSanitizeFilter.class);
            assertThat(context).hasSingleBean(LxGrayFilter.class);
            assertThat(context.getBean(KeyResolver.class)).isInstanceOf(LxTenantKeyResolver.class);
        });
    }

    @Test
    @DisplayName("非 reactive 环境不装配（servlet 服务引入本 starter 也不会被污染）")
    void shouldNotAssembleWithoutReactiveContext() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LxGatewayAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(LxHeaderSanitizeFilter.class);
                    assertThat(context).doesNotHaveBean(KeyResolver.class);
                });
    }

    @Test
    @DisplayName("enabled=false 时整体不装配")
    void shouldNotAssembleWhenDisabled() {
        reactiveRunner.withPropertyValues("lucidx.gateway.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(LxGrayFilter.class);
                    assertThat(context).doesNotHaveBean(KeyResolver.class);
                });
    }

    @Test
    @DisplayName("灰度与净化可独立关闭")
    void shouldSupportPartialSwitches() {
        reactiveRunner.withPropertyValues(
                        "lucidx.gateway.gray.enabled=false",
                        "lucidx.gateway.sanitize.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(LxGrayFilter.class);
                    assertThat(context).doesNotHaveBean(LxHeaderSanitizeFilter.class);
                    assertThat(context.getBean(KeyResolver.class)).isInstanceOf(LxTenantKeyResolver.class);
                });
    }

    @Test
    @DisplayName("与 SCG 同容器时：租户 KeyResolver 优先于 SCG 默认实现，且容器内只有它一个 KeyResolver")
    void shouldWinOverScgDefaultKeyResolver() {
        new ReactiveWebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        SslAutoConfiguration.class,
                        WebFluxAutoConfiguration.class,
                        // 故意把 SCG 配置写在前面：验证的是 @AutoConfiguration(before=...) 而非注册顺序
                        GatewayAutoConfiguration.class,
                        LxGatewayAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasBean("lxTenantKeyResolver");
                    assertThat(context).hasSingleBean(KeyResolver.class);
                    assertThat(context.getBean(KeyResolver.class)).isInstanceOf(LxTenantKeyResolver.class);
                });
    }

    @Test
    @DisplayName("业务自定义 KeyResolver 可覆盖默认实现")
    void shouldBackOffWhenUserProvidesKeyResolver() {
        KeyResolver custom = mock(KeyResolver.class);

        reactiveRunner.withBean(KeyResolver.class, () -> custom)
                .run(context -> assertThat(context.getBean(KeyResolver.class)).isSameAs(custom));
    }
}
