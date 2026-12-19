package com.lucidx.common.web.autoconfigure;

import com.lucidx.common.web.exception.GlobalExceptionHandler;
import com.lucidx.common.web.filter.TraceIdFilter;
import com.lucidx.common.web.filter.XssFilter;
import com.lucidx.common.web.jackson.LxJacksonCustomizer;
import com.lucidx.common.web.property.LxWebProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.DispatcherServlet;

/**
 * web starter 自动装配。
 *
 * <p>三条守门条件缺一不可：servlet web 环境、类路径有 Spring MVC、开关未关闭。
 * 装配类固定在本包，绝不落到 {@code com.lucidx.system.*} 这类会被业务扫描的包。</p>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({DispatcherServlet.class, OncePerRequestFilter.class})
@ConditionalOnProperty(prefix = "lucidx.web", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(LxWebProperties.class)
public class LxWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "lucidx.web.trace", name = "enabled", matchIfMissing = true)
    public TraceIdFilter lxTraceIdFilter(LxWebProperties properties) {
        return new TraceIdFilter(properties.getTrace());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "lucidx.web.xss", name = "enabled", matchIfMissing = true)
    public XssFilter lxXssFilter(LxWebProperties properties) {
        return new XssFilter(properties.getXss());
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler lxGlobalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnMissingBean
    public ObjectMapper lxObjectMapper(LxJacksonCustomizer customizer,
                                       com.lucidx.common.web.jackson.FieldProtectionModule fieldProtectionModule) {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        customizer.customize(mapper);
        mapper.registerModule(fieldProtectionModule);
        return mapper;
    }

    @Bean
    @ConditionalOnMissingBean
    public com.lucidx.common.web.jackson.FieldProtectionModule lxFieldProtectionModule() {
        return new com.lucidx.common.web.jackson.FieldProtectionModule();
    }

    @Bean
    @ConditionalOnMissingBean
    public com.lucidx.common.web.jackson.LxJacksonCustomizer lxJacksonCustomizer(LxWebProperties properties) {
        return new LxJacksonCustomizer(properties.getJackson());
    }
}
