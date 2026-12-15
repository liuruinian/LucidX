package com.lucidx.common.security.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.security.handler.LxJsonAccessDeniedHandler;
import com.lucidx.common.security.handler.LxJsonAuthenticationEntryPoint;
import com.lucidx.common.security.jwt.LxJwtAuthenticationConverter;
import com.lucidx.common.security.tenant.LxTenantResolver;
import com.lucidx.common.security.tenant.TenantContextFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("resource-server 自动装配四件套")
class LxSecurityAutoConfigurationTest {

    /** 安全链自身需要 HttpSecurity（由 @EnableWebSecurity 提供）与 JwtDecoder（由业务提供验签配置） */
    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LxSecurityAutoConfiguration.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(JwtDecoder.class, () -> token -> {
                throw new BadJwtException("stub decoder");
            });

    @Test
    @DisplayName("有 web 环境时装配安全链、权限映射、租户解析、租户过滤器与 401/403 处理器")
    void shouldAssembleBeansByDefault() {
        webRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(SecurityFilterChain.class);
            assertThat(context).hasSingleBean(LxJwtAuthenticationConverter.class);
            assertThat(context).hasSingleBean(LxTenantResolver.class);
            assertThat(context).hasSingleBean(TenantContextFilter.class);
            assertThat(context).hasSingleBean(LxJsonAuthenticationEntryPoint.class);
            assertThat(context).hasSingleBean(LxJsonAccessDeniedHandler.class);
        });
    }

    @Test
    @DisplayName("缺少 web 环境时不装配")
    void shouldNotAssembleWithoutServletWebContext() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LxSecurityAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TenantContextFilter.class);
                    assertThat(context).doesNotHaveBean(LxTenantResolver.class);
                });
    }

    @Test
    @DisplayName("enabled=false 时整体不装配")
    void shouldNotAssembleWhenDisabled() {
        webRunner.withPropertyValues("lucidx.security.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TenantContextFilter.class);
                    assertThat(context).doesNotHaveBean(LxJwtAuthenticationConverter.class);
                });
    }

    @Test
    @DisplayName("业务自定义租户解析器可覆盖默认实现")
    void shouldBackOffWhenUserProvidesResolver() {
        LxTenantResolver custom = mock(LxTenantResolver.class);

        webRunner.withBean(LxTenantResolver.class, () -> custom)
                .run(context -> assertThat(context.getBean(LxTenantResolver.class)).isSameAs(custom));
    }
}
