package com.lucidx.workflow.adapter.web;

import com.lucidx.workflow.app.WorkflowService;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({WorkflowController.class, WorkflowService.class})
public class WorkflowEndpoints {
}
