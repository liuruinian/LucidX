package com.lucidx.auth.config;

import feign.RequestInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Feign 配置：统一给内部契约请求加共享令牌头。
 */
@Configuration(proxyBeanMethods = false)
public class LxFeignConfiguration {

    @Bean
    public RequestInterceptor lxInternalTokenInterceptor(LxAuthProperties properties) {
        return new LxInternalTokenInterceptor(properties.getInternalToken());
    }
}
