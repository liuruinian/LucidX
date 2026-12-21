package com.lucidx.rule.adapter.web;

import com.lucidx.rule.app.RuleService;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({RuleController.class, RuleService.class})
public class RuleEndpoints {
}
