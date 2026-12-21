package com.lucidx.integration.adapter.web;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.lucidx.integration.app.IntegrationService;

@Configuration(proxyBeanMethods = false)
@Import({IntegrationController.class, IntegrationService.class, OpenStatusSecurity.class})
public class IntegrationEndpoints {
}
