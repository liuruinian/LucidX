package com.lucidx.integration.adapter.web;

import com.lucidx.integration.app.IntegrationService;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({IntegrationController.class, IntegrationService.class, OpenStatusSecurity.class})
public class IntegrationEndpoints {
}
