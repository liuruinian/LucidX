package com.lucidx.system.infrastructure.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.system.infrastructure.security.InternalApiProperties;
import com.lucidx.system.infrastructure.security.InternalTokenFilter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 内部接口鉴权的装配。
 *
 * <p>用 {@link FilterRegistrationBean} 显式登记，而不是把过滤器标 {@code @Component}：
 * 后者的 order 只能靠 {@code @Order} 猜，改一个数字就可能跑到安全链前面去。</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(InternalApiProperties.class)
public class SystemInternalApiConfiguration {

    @Bean
    public FilterRegistrationBean<InternalTokenFilter> lxInternalTokenFilter(
            InternalApiProperties properties, ObjectMapper objectMapper) {
        FilterRegistrationBean<InternalTokenFilter> registration =
                new FilterRegistrationBean<>(new InternalTokenFilter(properties, objectMapper));
        registration.setOrder(InternalTokenFilter.ORDER);
        registration.addUrlPatterns("/internal/*");
        registration.setEnabled(properties.isEnabled());
        return registration;
    }
}
