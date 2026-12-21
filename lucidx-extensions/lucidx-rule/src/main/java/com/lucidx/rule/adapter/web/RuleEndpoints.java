package com.lucidx.rule.adapter.web;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.lucidx.rule.app.RuleService;

@Configuration(proxyBeanMethods = false)
@Import({RuleController.class, RuleService.class})
public class RuleEndpoints {
}
