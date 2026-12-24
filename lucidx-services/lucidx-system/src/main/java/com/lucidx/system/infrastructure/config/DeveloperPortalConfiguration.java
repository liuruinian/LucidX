package com.lucidx.system.infrastructure.config;

import com.lucidx.system.config.DeveloperPortalProperties;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** 注册开发者门户配置，保证 Web 与隔离持久化测试使用同一属性契约。 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(DeveloperPortalProperties.class)
public class DeveloperPortalConfiguration {
}
