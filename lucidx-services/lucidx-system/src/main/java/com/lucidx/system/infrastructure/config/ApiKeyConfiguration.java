package com.lucidx.system.infrastructure.config;

import com.lucidx.system.config.ApiKeyProperties;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * API-Key 模块配置。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ApiKeyProperties.class)
@EnableScheduling
public class ApiKeyConfiguration {
}
