package com.lucidx.common.web.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.web.exception.GlobalExceptionHandler;
import com.lucidx.common.web.jackson.FieldProtectionModule;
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
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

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
                                       FieldProtectionModule fieldProtectionModule) {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        customizer.customize(mapper);
        mapper.registerModule(fieldProtectionModule);
        return mapper;
    }

    /**
     * Boot 4 默认 MVC 转换器不会消费 Jackson 2 ObjectMapper。仅替换 JSON 转换器，
     * 保留字节流、表单、文件等内置转换器。外部自定义 mapper 也应用字段保护。
     */
    @Bean
    @ConditionalOnMissingBean(name = "lxMvcJsonConfigurer")
    public WebMvcConfigurer lxMvcJsonConfigurer(ObjectMapper mapper, LxJacksonCustomizer customizer,
                                                 FieldProtectionModule protection) {
        ObjectMapper http = mapper.copy();
        customizer.customize(http);
        http.registerModule(protection);
        return new WebMvcConfigurer() {
            @Override
            public void configureMessageConverters(HttpMessageConverters.ServerBuilder builder) {
                builder.withJsonConverter(new MappingJackson2HttpMessageConverter(http));
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean
    public FieldProtectionModule lxFieldProtectionModule() {
        return new FieldProtectionModule();
    }

    @Bean
    @ConditionalOnMissingBean
    public com.lucidx.common.web.jackson.LxJacksonCustomizer lxJacksonCustomizer(LxWebProperties properties) {
        return new LxJacksonCustomizer(properties.getJackson());
    }
}
